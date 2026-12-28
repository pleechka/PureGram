import Foundation

/// A value a setting can hold. Stored as JSON in the settings files.
public protocol PGSettingValue: Codable, Equatable {}

extension Bool: PGSettingValue {}
extension Int: PGSettingValue {}
extension Int32: PGSettingValue {}
extension Int64: PGSettingValue {}
extension Double: PGSettingValue {}
extension String: PGSettingValue {}
extension Data: PGSettingValue {}
extension Optional: PGSettingValue where Wrapped: PGSettingValue {}
extension Array: PGSettingValue where Element: PGSettingValue {}
extension Dictionary: PGSettingValue where Key == String, Value: PGSettingValue {}
extension Set: PGSettingValue where Element: PGSettingValue {}
extension PGAccountID: PGSettingValue {}
extension PGPeerKey: PGSettingValue {}
extension PGMessageKey: PGSettingValue {}

/// JSON fragments of single values. Top-level fragments (`true`, `"text"`, `12`) are supported by
/// Foundation's coders since iOS 13.
enum PGSettingCodec {
    static func encode<Value: Encodable>(_ value: Value) -> Data? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        return try? encoder.encode(value)
    }

    static func decode<Value: Decodable>(_ type: Value.Type, from data: Data) -> Value? {
        return try? JSONDecoder().decode(type, from: data)
    }

    /// Compact JSON of an already parsed object (from `JSONSerialization`).
    static func fragment(fromJSONObject object: Any) -> Data? {
        if object is NSNull {
            return Data("null".utf8)
        }
        guard object is NSNumber || object is NSString || object is NSArray || object is NSDictionary else {
            return nil
        }
        return try? JSONSerialization.data(withJSONObject: object, options: [.fragmentsAllowed, .sortedKeys])
    }

    static func text(_ fragment: Data?) -> String {
        guard let fragment = fragment else {
            return "null"
        }
        return String(decoding: fragment, as: UTF8.self)
    }

    /// `"key"` with JSON escaping, for writing objects by hand from stored fragments.
    static func encodedKey(_ key: String) -> Data? {
        return PGSettingCodec.encode(key)
    }

    /// `{"a":<fragment>,"b":<fragment>}` with sorted keys, one entry per line.
    static func object(_ values: [String: Data]) -> Data {
        var result = Data()
        result.append(UInt8(ascii: "{"))
        var isFirst = true
        for key in values.keys.sorted() {
            guard let fragment = values[key], let encodedKey = PGSettingCodec.encodedKey(key) else {
                continue
            }
            if !isFirst {
                result.append(UInt8(ascii: ","))
            }
            isFirst = false
            result.append(UInt8(ascii: "\n"))
            result.append(encodedKey)
            result.append(UInt8(ascii: ":"))
            result.append(fragment)
        }
        if !isFirst {
            result.append(UInt8(ascii: "\n"))
        }
        result.append(UInt8(ascii: "}"))
        return result
    }

    /// Parses `{"key": <any JSON>}` into fragments; nil when the data is not a JSON object.
    static func fragments(ofObject object: Any?) -> [String: Data]? {
        guard let dictionary = object as? [String: Any] else {
            return nil
        }
        var result: [String: Data] = [:]
        for (key, value) in dictionary {
            if let fragment = PGSettingCodec.fragment(fromJSONObject: value) {
                result[key] = fragment
            }
        }
        return result
    }
}
