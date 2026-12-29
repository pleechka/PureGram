// Compiled into ShareExtensionContext (filegroup //PureGram/PGHooks:ShareExtensionHookSources).

import Foundation
import UIKit
import UniformTypeIdentifiers
import PGCore

/// PURE hook target: ShareRootController, before anything opens the accounts.
public func pgShareExtensionHoldsAccounts(appGroupPath: String) -> Bool {
    return FileManager.default.fileExists(atPath: appGroupPath + "/telegram-data/accounts-metadata")
}

public final class PGShareExtensionHandoffController: UIViewController {
    private static let answerTimeout: Double = 25.0
    private static let directoryPrefix = "puregram-handoff-"

    private enum Failure {
        case items
        case noAnswer
        case interrupted
    }

    private let extensionContextProvider: () -> NSExtensionContext?
    private let cancellation = PGShareHandoffCancellation()
    private let directory = URL(fileURLWithPath: NSTemporaryDirectory()).appendingPathComponent(PGShareExtensionHandoffController.directoryPrefix + UUID().uuidString, isDirectory: true)
    private let indicator = UIActivityIndicatorView(style: .large)
    private let titleLabel = UILabel()
    private let textLabel = UILabel()
    private let closeButton = UIButton(type: .system)
    private var isStarted = false
    private var isFinished = false

    public init(extensionContext: @escaping () -> NSExtensionContext?) {
        self.extensionContextProvider = extensionContext
        super.init(nibName: nil, bundle: nil)
        PGLocalization.shared.setTelegramLanguageCode(Locale.preferredLanguages.first ?? "")
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override public func viewDidLoad() {
        super.viewDidLoad()
        self.view.backgroundColor = .systemBackground

        self.titleLabel.font = .preferredFont(forTextStyle: .headline)
        self.textLabel.font = .preferredFont(forTextStyle: .subheadline)
        self.textLabel.textColor = .secondaryLabel
        for label in [self.titleLabel, self.textLabel] {
            label.numberOfLines = 0
            label.textAlignment = .center
            label.adjustsFontForContentSizeCategory = true
        }
        self.titleLabel.text = PGStrings.Handoff.Progress.title
        self.textLabel.text = PGStrings.Handoff.Progress.text
        self.closeButton.titleLabel?.font = .preferredFont(forTextStyle: .body)
        self.closeButton.setTitle(PGStrings.Handoff.close, for: .normal)
        self.closeButton.addTarget(self, action: #selector(self.closePressed), for: .touchUpInside)
        self.indicator.startAnimating()

        let stack = UIStackView(arrangedSubviews: [self.indicator, self.titleLabel, self.textLabel, self.closeButton])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 12.0
        stack.setCustomSpacing(24.0, after: self.textLabel)
        stack.translatesAutoresizingMaskIntoConstraints = false
        self.view.addSubview(stack)
        let width = stack.widthAnchor.constraint(equalTo: self.view.safeAreaLayoutGuide.widthAnchor, constant: -48.0)
        width.priority = .defaultHigh
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: self.view.safeAreaLayoutGuide.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: self.view.safeAreaLayoutGuide.centerYAnchor),
            stack.widthAnchor.constraint(lessThanOrEqualToConstant: 420.0),
            width
        ])
    }

    override public func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if self.isStarted {
            return
        }
        self.isStarted = true
        self.start()
    }

    private func start() {
        let inputItems = self.extensionContextProvider()?.inputItems ?? []
        let directory = self.directory
        let temporaryPath = NSTemporaryDirectory()
        for name in (try? FileManager.default.contentsOfDirectory(atPath: temporaryPath)) ?? [] where name.hasPrefix(PGShareExtensionHandoffController.directoryPrefix) {
            try? FileManager.default.removeItem(atPath: (temporaryPath as NSString).appendingPathComponent(name))
        }
        PGShareExtensionItems.collect(inputItems, into: directory, isCancelled: self.cancellation.check) { [weak self] files in
            DispatchQueue.main.async { [weak self] in
                guard let self, !self.isFinished else {
                    try? FileManager.default.removeItem(at: directory)
                    return
                }
                if files.isEmpty {
                    self.fail(.items)
                } else {
                    self.handOver(files)
                }
            }
        }
    }

    private func handOver(_ files: [PGShareHandoffFile]) {
        let link = PGShareHandoffLink.make()
        let cancellation = self.cancellation
        guard self.openApp(link.url) else {
            self.fail(.noAnswer)
            return
        }
        // Another app is shown the moment PureGram opens, and iOS stops the extensions of an app that left the
        // screen; this keeps the extension running until the files are through.
        let finished = DispatchSemaphore(value: 0)
        ProcessInfo.processInfo.performExpiringActivity(withReason: "org.puregram.share") { expired in
            if expired {
                cancellation.cancel()
            } else {
                finished.wait()
            }
        }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let failure: Failure?
            do {
                try PGShareHandoff.send(files, link: link, timeout: PGShareExtensionHandoffController.answerTimeout, isCancelled: cancellation.check)
                failure = nil
            } catch PGShareHandoffError.noAnswer {
                failure = .noAnswer
            } catch {
                failure = .interrupted
            }
            DispatchQueue.main.async { [weak self] in
                if let self, !self.isFinished {
                    if let failure {
                        self.fail(failure)
                    } else {
                        self.finish(cancelled: false)
                    }
                }
                finished.signal()
            }
        }
    }

    private func openApp(_ url: URL) -> Bool {
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                if #available(iOS 18.0, *) {
                    application.open(url, options: [:], completionHandler: nil)
                } else {
                    let _ = application.perform(NSSelectorFromString("openURL:"), with: url)
                }
                return true
            }
            responder = current.next
        }
        return false
    }

    private func fail(_ failure: Failure) {
        self.cancellation.cancel()
        try? FileManager.default.removeItem(at: self.directory)
        self.indicator.stopAnimating()
        self.titleLabel.text = PGStrings.Handoff.Failure.title
        switch failure {
        case .items:
            self.textLabel.text = PGStrings.Handoff.Failure.items
        case .noAnswer:
            self.textLabel.text = PGStrings.Handoff.Failure.noAnswer
        case .interrupted:
            self.textLabel.text = PGStrings.Handoff.Failure.interrupted
        }
        UIAccessibility.post(notification: .screenChanged, argument: self.titleLabel)
    }

    private func finish(cancelled: Bool) {
        if self.isFinished {
            return
        }
        self.isFinished = true
        self.cancellation.cancel()
        try? FileManager.default.removeItem(at: self.directory)
        let extensionContext = self.extensionContextProvider()
        if cancelled {
            extensionContext?.cancelRequest(withError: NSError(domain: NSCocoaErrorDomain, code: NSUserCancelledError))
        } else {
            extensionContext?.completeRequest(returningItems: nil, completionHandler: nil)
        }
    }

    @objc private func closePressed() {
        self.finish(cancelled: true)
    }
}

private final class PGShareHandoffCancellation {
    private let lock = NSLock()
    private var isCancelled = false

    func cancel() {
        self.lock.lock()
        self.isCancelled = true
        self.lock.unlock()
    }

    func check() -> Bool {
        self.lock.lock()
        defer {
            self.lock.unlock()
        }
        return self.isCancelled
    }
}

enum PGShareExtensionItems {
    private static let itemTimeout: Double = 180.0

    private struct Source {
        let provider: NSItemProvider
        let kind: PGShareHandoffItem.Kind
        let type: String
    }

    static func collect(_ inputItems: [Any], into directory: URL, isCancelled: @escaping () -> Bool, completion: @escaping ([PGShareHandoffFile]) -> Void) {
        let sources = PGShareExtensionItems.sources(inputItems)
        DispatchQueue.global(qos: .userInitiated).async {
            var result: [PGShareHandoffFile] = []
            for (index, source) in sources.enumerated() {
                if isCancelled() {
                    break
                }
                let folder = directory.appendingPathComponent("\(index)", isDirectory: true)
                try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
                if let file = PGShareExtensionItems.load(source, into: folder) {
                    result.append(file)
                }
            }
            completion(result)
        }
    }

    private static func sources(_ inputItems: [Any]) -> [Source] {
        var result: [Source] = []
        for item in inputItems {
            for provider in (item as? NSExtensionItem)?.attachments ?? [] {
                guard let (kind, type) = PGShareExtensionItems.kind(provider) else {
                    continue
                }
                let source = Source(provider: provider, kind: kind, type: type)
                if kind == .link {
                    result = [source]
                    break
                }
                result.append(source)
            }
        }
        return result
    }

    private static func kind(_ provider: NSItemProvider) -> (PGShareHandoffItem.Kind, String)? {
        let known: [(PGShareHandoffItem.Kind, UTType)] = [
            (.audio, .audio),
            (.video, .movie),
            (.gif, .gif),
            (.image, .image),
            (.file, .fileURL),
            (.link, .url),
            (.contact, .vCard),
            (.text, .text)
        ]
        for (kind, type) in known {
            if provider.hasItemConformingToTypeIdentifier(type.identifier) {
                return (kind, type.identifier)
            }
        }
        guard let type = provider.registeredTypeIdentifiers.first else {
            return nil
        }
        return (.file, type)
    }

    private final class Loaded {
        var file: PGShareHandoffFile?
    }

    private static func load(_ source: Source, into folder: URL) -> PGShareHandoffFile? {
        let loaded = Loaded()
        let done = DispatchSemaphore(value: 0)
        source.provider.loadItem(forTypeIdentifier: source.type, options: nil) { value, _ in
            // A file is only sure to exist until this returns.
            loaded.file = PGShareExtensionItems.store(value, source: source, into: folder)
            done.signal()
        }
        if done.wait(timeout: .now() + PGShareExtensionItems.itemTimeout) == .timedOut {
            return nil
        }
        if let file = loaded.file {
            return file
        }
        let _ = source.provider.loadFileRepresentation(forTypeIdentifier: source.type) { url, _ in
            loaded.file = url.flatMap { PGShareExtensionItems.store($0 as NSURL, source: source, into: folder) }
            done.signal()
        }
        if done.wait(timeout: .now() + PGShareExtensionItems.itemTimeout) == .timedOut {
            return nil
        }
        return loaded.file
    }

    private static func store(_ value: NSSecureCoding?, source: Source, into folder: URL) -> PGShareHandoffFile? {
        if let url = value as? URL {
            if url.isFileURL {
                return PGShareExtensionItems.copy(url, source: source, into: folder)
            }
            return PGShareExtensionItems.write(Data(url.absoluteString.utf8), kind: .link, name: "link.txt", into: folder)
        }
        if let image = value as? UIImage {
            guard let data = image.jpegData(compressionQuality: 0.95) else {
                return nil
            }
            return PGShareExtensionItems.write(data, kind: .image, name: "image.jpg", into: folder)
        }
        if let text = value as? String {
            return PGShareExtensionItems.write(Data(text.utf8), kind: source.kind == .link ? .link : .text, name: "text.txt", into: folder)
        }
        if let text = value as? NSAttributedString {
            return PGShareExtensionItems.write(Data(text.string.utf8), kind: .text, name: "text.txt", into: folder)
        }
        if let data = value as? Data {
            if source.type == UTType.fileURL.identifier || source.kind == .link, let url = URL(dataRepresentation: data, relativeTo: nil) {
                return PGShareExtensionItems.store(url as NSURL, source: source, into: folder)
            }
            return PGShareExtensionItems.write(data, kind: source.kind, name: PGShareExtensionItems.name(source), into: folder)
        }
        return nil
    }

    private static func copy(_ url: URL, source: Source, into folder: URL) -> PGShareHandoffFile? {
        let isAccessed = url.startAccessingSecurityScopedResource()
        defer {
            if isAccessed {
                url.stopAccessingSecurityScopedResource()
            }
        }
        let name = url.lastPathComponent.isEmpty ? PGShareExtensionItems.name(source) : url.lastPathComponent
        let target = folder.appendingPathComponent("content")
        try? FileManager.default.removeItem(at: target)
        guard (try? FileManager.default.copyItem(at: url, to: target)) != nil else {
            return nil
        }
        return PGShareExtensionItems.file(target, kind: source.kind == .text || source.kind == .link ? .file : source.kind, name: name)
    }

    private static func write(_ data: Data, kind: PGShareHandoffItem.Kind, name: String, into folder: URL) -> PGShareHandoffFile? {
        let target = folder.appendingPathComponent("content")
        guard (try? data.write(to: target)) != nil else {
            return nil
        }
        return PGShareExtensionItems.file(target, kind: kind, name: name)
    }

    private static func file(_ url: URL, kind: PGShareHandoffItem.Kind, name: String) -> PGShareHandoffFile? {
        guard let attributes = try? FileManager.default.attributesOfItem(atPath: url.path), attributes[.type] as? FileAttributeType == .typeRegular, let size = (attributes[.size] as? NSNumber)?.int64Value else {
            return nil
        }
        return PGShareHandoffFile(item: PGShareHandoffItem(kind: kind, name: name, size: size), url: url)
    }

    private static func name(_ source: Source) -> String {
        let name = source.provider.suggestedName ?? "file"
        let type = source.provider.registeredTypeIdentifiers.lazy.compactMap { UTType($0) }.first(where: { $0.preferredFilenameExtension != nil })
        guard (name as NSString).pathExtension.isEmpty, let pathExtension = type?.preferredFilenameExtension else {
            return name
        }
        return "\(name).\(pathExtension)"
    }
}
