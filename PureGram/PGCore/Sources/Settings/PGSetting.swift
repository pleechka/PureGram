import Foundation
import SwiftSignalKit

/// Where a non-account setting is stored.
/// - `global`: `<appGroup>/puregram/settings/global.json`, read by the app only.
/// - `appGroup`: `<appGroup>/puregram/settings/shared.json`, small, read by the app and the
///   extensions (declare such settings in PGFeaturesShared with `.extensions`).
/// Account-scoped settings are `PGAccountSetting`.
public enum PGSettingScope: Equatable {
    case global
    case appGroup
}

public struct PGSettingFlags: OptionSet {
    public let rawValue: Int

    public init(rawValue: Int) {
        self.rawValue = rawValue
    }

    /// Secrets, hashes, tokens and internal state: never exported, imported or reset by
    /// "Reset all". The owning feature manages them.
    public static let noExport = PGSettingFlags(rawValue: 1 << 0)
    /// Read by the notification service / share extensions. Requires `.appGroup` scope or an
    /// account setting, and a declaration in PGFeaturesShared (linked into the extensions).
    public static let extensions = PGSettingFlags(rawValue: 1 << 1)
    /// The menu shows the localized "Restart required" footer after a change.
    public static let requiresRestart = PGSettingFlags(rawValue: 1 << 2)
}

/// What the store needs from any setting, without knowing its value type.
protocol PGAnySettingDescriptor: AnyObject {
    var key: String { get }
    var storageKind: PGSettingStorageKind { get }
    var flags: PGSettingFlags { get }

    /// Applies a stored JSON fragment (`nil`: absent, read the default). True when the value changed.
    func applyStored(_ fragment: Data?, account: PGAccountID?) -> Bool
    /// The value to write, or nil when it equals the default (the key is then dropped from the file).
    func storageFragment(account: PGAccountID?) -> Data?
    /// The current value, always encoded (export, diff display).
    func currentFragment(account: PGAccountID?) -> Data?
    /// Decodes an imported fragment; nil when it does not fit the type.
    func importCandidate(_ fragment: Data, account: PGAccountID?) -> PGSettingImportCandidate?
    /// Writes through the normal path (signals, persistence).
    func applyImported(_ fragment: Data, account: PGAccountID?)
    func resetValue(account: PGAccountID?)
    func dropAccount(_ account: PGAccountID)
    #if DEBUG
    var debugWasRead: Bool { get }
    #endif
}

enum PGSettingStorageKind: Equatable {
    case global
    case appGroup
    case account
}

struct PGSettingImportCandidate {
    let isChange: Bool
    let oldText: String
    let newText: String
    let canonicalFragment: Data
}

/// A global or App Group setting.
///
/// Declare it once, as a `static let` in the feature's enum, and touch every declaration from the
/// module's `register()` so the registry knows it before export, search and migrations:
///
///     enum GhostModeSettings {
///         static let hideReadReceipts = PGSetting<Bool>("ghostMode.hideReadReceipts", default: false)
///     }
///
/// `value` is the hot path: an uncontended lock and a copy of the value.
public final class PGSetting<Value: PGSettingValue> {
    public let key: String
    public let defaultValue: Value
    public let scope: PGSettingScope
    public let flags: PGSettingFlags

    let cell: PGValueCell<Value>

    public init(_ key: String, default defaultValue: Value, scope: PGSettingScope = .global, flags: PGSettingFlags = []) {
        self.key = key
        self.defaultValue = defaultValue
        self.scope = scope
        self.flags = flags
        self.cell = PGValueCell(defaultValue)

        assert(PGSettingsStore.isValidKey(key), "Setting key must be <feature>.<key> in camelCase: \(key)")
        assert(!flags.contains(.extensions) || scope == .appGroup, "\(key): .extensions needs scope .appGroup")
        PGSettingsStore.shared.register(self)
    }

    /// Current value. Safe on any thread; the hot path.
    public var value: Value {
        #if DEBUG
        if PGSettingsStore.debugIsExtensionProcess && !self.flags.contains(.extensions) {
            PGSettingsStore.shared.debugNoteExtensionRead(key: self.key)
        }
        return self.cell.currentMarkingRead
        #else
        return self.cell.current
        #endif
    }

    public func set(_ value: Value) {
        guard PGSettingsStore.shared.canWrite(key: self.key) else {
            return
        }
        if self.cell.update(value) {
            PGSettingsStore.shared.didChange(self, account: nil)
        }
    }

    public func reset() {
        self.set(self.defaultValue)
    }

    public var isDefault: Bool {
        return self.cell.current == self.defaultValue
    }

    /// The current value first, then every distinct change. Delivered on the writer's thread.
    public var signal: Signal<Value, NoError> {
        return self.cell.signal()
    }
}

extension PGSetting: PGAnySettingDescriptor {
    var storageKind: PGSettingStorageKind {
        switch self.scope {
        case .global:
            return .global
        case .appGroup:
            return .appGroup
        }
    }

    func applyStored(_ fragment: Data?, account: PGAccountID?) -> Bool {
        return self.cell.update(PGSettingDecoding.value(fragment, default: self.defaultValue, key: self.key))
    }

    func storageFragment(account: PGAccountID?) -> Data? {
        let current = self.cell.current
        if current == self.defaultValue {
            return nil
        }
        return PGSettingCodec.encode(current)
    }

    func currentFragment(account: PGAccountID?) -> Data? {
        return PGSettingCodec.encode(self.cell.current)
    }

    func importCandidate(_ fragment: Data, account: PGAccountID?) -> PGSettingImportCandidate? {
        return PGSettingDecoding.importCandidate(fragment, current: self.cell.current)
    }

    func applyImported(_ fragment: Data, account: PGAccountID?) {
        guard let value = PGSettingCodec.decode(Value.self, from: fragment) else {
            return
        }
        self.set(value)
    }

    func resetValue(account: PGAccountID?) {
        self.reset()
    }

    func dropAccount(_ account: PGAccountID) {
    }

    #if DEBUG
    var debugWasRead: Bool {
        return self.cell.debugWasRead
    }
    #endif
}

/// A setting with one value per Telegram account, stored in the account's own directory
/// (`<account.basePath>/puregram/settings.json`), so it leaves together with the account.
/// Exceptions, archives, bookmarks and per-account substitutions belong here.
public final class PGAccountSetting<Value: PGSettingValue> {
    public let key: String
    public let defaultValue: Value
    public let flags: PGSettingFlags

    let cell: PGAccountValueCell<Value>

    public init(_ key: String, default defaultValue: Value, flags: PGSettingFlags = []) {
        self.key = key
        self.defaultValue = defaultValue
        self.flags = flags
        self.cell = PGAccountValueCell(defaultValue: defaultValue)

        assert(PGSettingsStore.isValidKey(key), "Setting key must be <feature>.<key> in camelCase: \(key)")
        PGSettingsStore.shared.register(self)
    }

    /// Value for an account; the default for accounts that are not registered. The hot path.
    public func value(for account: PGAccountID) -> Value {
        #if DEBUG
        if PGSettingsStore.debugIsExtensionProcess && !self.flags.contains(.extensions) {
            PGSettingsStore.shared.debugNoteExtensionRead(key: self.key)
        }
        return self.cell.currentMarkingRead(for: account)
        #else
        return self.cell.current(for: account)
        #endif
    }

    public func set(_ value: Value, for account: PGAccountID) {
        guard PGSettingsStore.shared.canWrite(key: self.key) else {
            return
        }
        guard PGSettingsStore.shared.isAccountRegistered(account) else {
            PGLog.warning("settings", "\(self.key): write for an account that is not registered")
            return
        }
        if self.cell.update(value, for: account) {
            PGSettingsStore.shared.didChange(self, account: account)
        }
    }

    public func reset(for account: PGAccountID) {
        self.set(self.defaultValue, for: account)
    }

    public func isDefault(for account: PGAccountID) -> Bool {
        return self.cell.current(for: account) == self.defaultValue
    }

    /// The account's current value first, then every distinct change.
    public func signal(for account: PGAccountID) -> Signal<Value, NoError> {
        return self.cell.signal(for: account)
    }
}

extension PGAccountSetting: PGAnySettingDescriptor {
    var storageKind: PGSettingStorageKind {
        return .account
    }

    func applyStored(_ fragment: Data?, account: PGAccountID?) -> Bool {
        guard let account = account else {
            return false
        }
        let value = PGSettingDecoding.value(fragment, default: self.defaultValue, key: self.key)
        return self.cell.update(value, for: account)
    }

    func storageFragment(account: PGAccountID?) -> Data? {
        guard let account = account else {
            return nil
        }
        let current = self.cell.current(for: account)
        if current == self.defaultValue {
            return nil
        }
        return PGSettingCodec.encode(current)
    }

    func currentFragment(account: PGAccountID?) -> Data? {
        guard let account = account else {
            return nil
        }
        return PGSettingCodec.encode(self.cell.current(for: account))
    }

    func importCandidate(_ fragment: Data, account: PGAccountID?) -> PGSettingImportCandidate? {
        guard let account = account else {
            return nil
        }
        return PGSettingDecoding.importCandidate(fragment, current: self.cell.current(for: account))
    }

    func applyImported(_ fragment: Data, account: PGAccountID?) {
        guard let account = account, let value = PGSettingCodec.decode(Value.self, from: fragment) else {
            return
        }
        self.set(value, for: account)
    }

    func resetValue(account: PGAccountID?) {
        guard let account = account else {
            return
        }
        self.reset(for: account)
    }

    func dropAccount(_ account: PGAccountID) {
        self.cell.update(nil, for: account)
    }

    #if DEBUG
    var debugWasRead: Bool {
        return self.cell.debugWasRead
    }
    #endif
}

enum PGSettingDecoding {
    static func value<Value: PGSettingValue>(_ fragment: Data?, default defaultValue: Value, key: String) -> Value {
        guard let fragment = fragment else {
            return defaultValue
        }
        if let value = PGSettingCodec.decode(Value.self, from: fragment) {
            return value
        }
        // A stored value of another type (the declaration changed): read the default. The stored
        // fragment stays in the file until the setting is written again.
        PGLog.warning("settings", "\(key): stored value does not match the declared type")
        return defaultValue
    }

    static func importCandidate<Value: PGSettingValue>(_ fragment: Data, current: Value) -> PGSettingImportCandidate? {
        guard let newValue = PGSettingCodec.decode(Value.self, from: fragment) else {
            return nil
        }
        guard let canonical = PGSettingCodec.encode(newValue) else {
            return nil
        }
        return PGSettingImportCandidate(
            isChange: newValue != current,
            oldText: PGSettingCodec.text(PGSettingCodec.encode(current)),
            newText: PGSettingCodec.text(canonical),
            canonicalFragment: canonical
        )
    }
}
