import CryptoKit
import Foundation
import Security
import SwiftSignalKit

/// The proxy PureGram's own requests go through. Only SOCKS5 can carry a `URLSession` request;
/// MTProxy and WEB proxies can not (see `PGNetwork.isDirectConnectionAllowedProvider`).
public enum PGProxy: Equatable {
    case socks5(host: String, port: Int, username: String?, password: String?)
}

public struct PGNetworkRequest {
    public var url: URL
    /// ETag of the copy the caller already has; a 304 answers `notModified`.
    public var etag: String?
    /// Raw P-256 public keys (64-byte x‖y, 65-byte X9.63 or DER). Empty: no signature check.
    public var signingKeys: [Data]
    public var maxBytes: Int
    /// Response header that carries the signature; nil: the one whose name ends in `-Signature`.
    public var signatureHeader: String?
    /// Bytes signed in front of the body (a domain-separation context, so a list signed by the
    /// same key for another purpose is not accepted here). Empty: the body alone is signed.
    public var signatureContext: Data
    /// Not nil: sent with POST as JSON.
    public var body: Data?
    /// The `Authorization` header.
    public var authorization: String?
    /// SHA-256 of the one certificate the server may show, lowercase hex. It needs no known issuer then.
    public var pinnedCertificate: String?
    /// Asked for by the user: goes directly when the proxy that is on can not carry it.
    public var isUserInitiated: Bool

    public init(url: URL, etag: String? = nil, signingKeys: [Data] = [], maxBytes: Int = 8 * 1024 * 1024, signatureHeader: String? = nil, signatureContext: Data = Data(), body: Data? = nil, authorization: String? = nil, pinnedCertificate: String? = nil, isUserInitiated: Bool = false) {
        self.url = url
        self.etag = etag
        self.signingKeys = signingKeys
        self.maxBytes = maxBytes
        self.signatureHeader = signatureHeader
        self.signatureContext = signatureContext
        self.body = body
        self.authorization = authorization
        self.pinnedCertificate = pinnedCertificate
        self.isUserInitiated = isUserInitiated
    }
}

public struct PGNetworkResponse {
    public let data: Data?
    public let etag: String?
    public let notModified: Bool

    public init(data: Data?, etag: String?, notModified: Bool) {
        self.data = data
        self.etag = etag
        self.notModified = notModified
    }
}

public enum PGNetworkError: Error, Equatable {
    case network
    case http(Int)
    case tooLarge
    case badSignature
    case cancelled
}

/// The one HTTP client for PureGram's own catalogs (masks, badges, …).
///
/// - Ephemeral `URLSession`: no cookies, no cache, no credential storage; a fixed user agent.
/// - Only `https`, redirects only to `https`.
/// - The user's SOCKS5 proxy from Telegram's settings (set by the TelegramCore bridge). While the
///   user has an MTProxy or WEB proxy on, direct requests are refused (except `isUserInitiated`): they would
///   leave outside the proxy the user chose.
/// - Body signature: base64 DER ECDSA P-256 / SHA-256 over `signatureContext ‖ body`, in the
///   response header `signatureHeader` (by default the one that ends in `-Signature`, no context — the body alone).
/// - Nothing about the user goes into a request: no ids, no device data. The exceptions, PureGram's own server: the
///   anonymous counter (PGUsage) and the list of badges (PGNickBadgeRegistry), described in PRIVACY.md. Callers must not put ids into URLs either.
public final class PGNetwork {
    public static let shared = PGNetwork()

    static let userAgent = "PureGram"
    static let timeout: Double = 30.0

    private let lock = PGUnfairLock()
    private var currentProxyProvider: (() -> PGProxy?)?
    private var currentDirectProvider: (() -> Bool)?
    private var sessionBox: PGNetworkSessionBox?

    init() {
    }

    /// Set by the TelegramCore bridge from the active `ProxySettings` (SOCKS5 only).
    public var proxyProvider: (() -> PGProxy?)? {
        get {
            return self.lock.withLock {
                return self.currentProxyProvider
            }
        }
        set {
            self.lock.withLock {
                self.currentProxyProvider = newValue
            }
        }
    }

    /// Set by the TelegramCore bridge: false while a proxy that can not carry HTTP (MTProxy, WEB)
    /// is on. Unset means direct connections are allowed.
    public var isDirectConnectionAllowedProvider: (() -> Bool)? {
        get {
            return self.lock.withLock {
                return self.currentDirectProvider
            }
        }
        set {
            self.lock.withLock {
                self.currentDirectProvider = newValue
            }
        }
    }

    public func fetch(_ request: PGNetworkRequest) -> Signal<PGNetworkResponse, PGNetworkError> {
        return Signal { [weak self] subscriber in
            guard let strongSelf = self else {
                subscriber.putError(.cancelled)
                return EmptyDisposable
            }
            guard request.url.scheme?.lowercased() == "https" else {
                PGLog.warning("network", "only https requests are allowed")
                subscriber.putError(.network)
                return EmptyDisposable
            }
            let proxy = strongSelf.proxyProvider?()
            if proxy == nil, !request.isUserInitiated, let isDirectAllowed = strongSelf.isDirectConnectionAllowedProvider, !isDirectAllowed() {
                PGLog.info("network", "request skipped: the active proxy can not carry it")
                subscriber.putError(.network)
                return EmptyDisposable
            }
            let box = strongSelf.session(for: proxy)
            let task = box.session.dataTask(with: PGNetwork.makeURLRequest(request))
            box.delegate.track(task: task, request: request, completion: { result in
                switch result {
                case let .success(response):
                    subscriber.putNext(response)
                    subscriber.putCompletion()
                case let .failure(error):
                    subscriber.putError(error)
                }
            })
            task.resume()
            let delegate = box.delegate
            return ActionDisposable {
                delegate.forget(task: task)
                task.cancel()
            }
        }
    }

    // MARK: - Internal

    static func makeURLRequest(_ request: PGNetworkRequest) -> URLRequest {
        var urlRequest = URLRequest(url: request.url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: PGNetwork.timeout)
        urlRequest.httpMethod = "GET"
        urlRequest.httpShouldHandleCookies = false
        urlRequest.setValue(PGNetwork.userAgent, forHTTPHeaderField: "User-Agent")
        urlRequest.setValue("application/json, */*", forHTTPHeaderField: "Accept")
        if let etag = request.etag, !etag.isEmpty {
            urlRequest.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        if let body = request.body {
            urlRequest.httpMethod = "POST"
            urlRequest.httpBody = body
            urlRequest.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        if let authorization = request.authorization {
            urlRequest.setValue(authorization, forHTTPHeaderField: "Authorization")
        }
        return urlRequest
    }

    static func makeConfiguration(proxy: PGProxy?) -> URLSessionConfiguration {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        configuration.httpCookieStorage = nil
        configuration.httpCookieAcceptPolicy = .never
        configuration.httpShouldSetCookies = false
        configuration.urlCredentialStorage = nil
        configuration.timeoutIntervalForRequest = PGNetwork.timeout
        configuration.timeoutIntervalForResource = PGNetwork.timeout * 4.0
        configuration.httpAdditionalHeaders = [:]
        if let proxy = proxy {
            configuration.connectionProxyDictionary = PGNetwork.proxyDictionary(proxy)
        }
        return configuration
    }

    /// `URLSession` SOCKS keys. The `kCFNetworkProxiesSOCKS*` constants are macOS only; their
    /// string values are what iOS reads too.
    static func proxyDictionary(_ proxy: PGProxy) -> [AnyHashable: Any] {
        switch proxy {
        case let .socks5(host, port, username, password):
            var dictionary: [AnyHashable: Any] = [
                "SOCKSEnable": 1,
                "SOCKSProxy": host,
                "SOCKSPort": port,
                kCFStreamPropertySOCKSVersion as String: kCFStreamSocketSOCKSVersion5 as String
            ]
            if let username = username, !username.isEmpty {
                dictionary[kCFStreamPropertySOCKSUser as String] = username
            }
            if let password = password, !password.isEmpty {
                dictionary[kCFStreamPropertySOCKSPassword as String] = password
            }
            return dictionary
        }
    }

    static func hexDigest(_ data: Data) -> String {
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    static func publicKey(from data: Data) -> P256.Signing.PublicKey? {
        if let key = try? P256.Signing.PublicKey(rawRepresentation: data) {
            return key
        }
        if let key = try? P256.Signing.PublicKey(x963Representation: data) {
            return key
        }
        if let key = try? P256.Signing.PublicKey(derRepresentation: data) {
            return key
        }
        return nil
    }

    /// True when `signatureBase64` is a valid signature of `body` by any of `keys`.
    static func isValidSignature(body: Data, signatureBase64: String?, keys: [Data]) -> Bool {
        guard let signatureBase64 = signatureBase64, let signatureData = Data(base64Encoded: signatureBase64.trimmingCharacters(in: .whitespaces)) else {
            return false
        }
        guard let signature = try? P256.Signing.ECDSASignature(derRepresentation: signatureData) else {
            return false
        }
        for keyData in keys {
            if let key = PGNetwork.publicKey(from: keyData), key.isValidSignature(signature, for: body) {
                return true
            }
        }
        return false
    }

    /// Validates a finished response (status, size, signature).
    static func validate(status: Int, body: Data, headers: [AnyHashable: Any], request: PGNetworkRequest) -> Result<PGNetworkResponse, PGNetworkError> {
        let etag = PGNetwork.headerValue("ETag", in: headers)
        if status == 304 {
            return .success(PGNetworkResponse(data: nil, etag: etag ?? request.etag, notModified: true))
        }
        guard (200 ..< 300).contains(status) else {
            return .failure(.http(status))
        }
        if body.count > request.maxBytes {
            return .failure(.tooLarge)
        }
        if !request.signingKeys.isEmpty {
            let signature: String?
            if let name = request.signatureHeader {
                signature = PGNetwork.headerValue(name, in: headers)
            } else {
                signature = PGNetwork.signatureValue(in: headers)
            }
            var signed = request.signatureContext
            signed.append(body)
            if !PGNetwork.isValidSignature(body: signed, signatureBase64: signature, keys: request.signingKeys) {
                return .failure(.badSignature)
            }
        }
        return .success(PGNetworkResponse(data: body, etag: etag, notModified: false))
    }

    /// Whoever publishes a catalog names the header (`X-<name>-Signature`); a wrong one can not pass,
    /// because the value is checked against the request's keys.
    static func signatureValue(in headers: [AnyHashable: Any]) -> String? {
        for (key, value) in headers {
            if let key = key as? String, key.lowercased().hasSuffix("-signature") {
                return value as? String
            }
        }
        return nil
    }

    static func headerValue(_ name: String, in headers: [AnyHashable: Any]) -> String? {
        let lowercasedName = name.lowercased()
        for (key, value) in headers {
            if let key = key as? String, key.lowercased() == lowercasedName {
                return value as? String
            }
        }
        return nil
    }

    private func session(for proxy: PGProxy?) -> PGNetworkSessionBox {
        return self.lock.withLock { () -> PGNetworkSessionBox in
            if let box = self.sessionBox, box.proxy == proxy {
                return box
            }
            self.sessionBox?.session.finishTasksAndInvalidate()
            let box = PGNetworkSessionBox(proxy: proxy)
            self.sessionBox = box
            return box
        }
    }
}

private final class PGNetworkSessionBox {
    let proxy: PGProxy?
    let delegate: PGNetworkSessionDelegate
    let session: URLSession

    init(proxy: PGProxy?) {
        self.proxy = proxy
        self.delegate = PGNetworkSessionDelegate()
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        queue.name = "org.puregram.network"
        self.session = URLSession(configuration: PGNetwork.makeConfiguration(proxy: proxy), delegate: self.delegate, delegateQueue: queue)
    }
}

private final class PGNetworkTaskContext {
    let request: PGNetworkRequest
    let completion: (Result<PGNetworkResponse, PGNetworkError>) -> Void
    var body = Data()

    init(request: PGNetworkRequest, completion: @escaping (Result<PGNetworkResponse, PGNetworkError>) -> Void) {
        self.request = request
        self.completion = completion
    }
}

private final class PGNetworkSessionDelegate: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    private let lock = PGUnfairLock()
    private var contexts: [Int: PGNetworkTaskContext] = [:]

    func track(task: URLSessionTask, request: PGNetworkRequest, completion: @escaping (Result<PGNetworkResponse, PGNetworkError>) -> Void) {
        let context = PGNetworkTaskContext(request: request, completion: completion)
        self.lock.withLock {
            self.contexts[task.taskIdentifier] = context
        }
    }

    /// The subscriber went away: no more events for this task.
    func forget(task: URLSessionTask) {
        self.lock.withLock {
            self.contexts[task.taskIdentifier] = nil
        }
    }

    private func context(for task: URLSessionTask) -> PGNetworkTaskContext? {
        return self.lock.withLock {
            return self.contexts[task.taskIdentifier]
        }
    }

    private func take(_ task: URLSessionTask) -> PGNetworkTaskContext? {
        return self.lock.withLock {
            return self.contexts.removeValue(forKey: task.taskIdentifier)
        }
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        guard let context = self.context(for: dataTask) else {
            return
        }
        var expectedLength: Int64 = -1
        if let response = dataTask.response {
            expectedLength = response.expectedContentLength
        }
        if expectedLength > Int64(context.request.maxBytes) || context.body.count + data.count > context.request.maxBytes {
            if let context = self.take(dataTask) {
                context.completion(.failure(.tooLarge))
            }
            dataTask.cancel()
            return
        }
        context.body.append(data)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        if request.url?.scheme?.lowercased() == "https" {
            var redirected = request
            redirected.httpShouldHandleCookies = false
            completionHandler(redirected)
        } else {
            completionHandler(nil)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge, completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
        guard challenge.protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust, let pinned = self.context(for: task)?.request.pinnedCertificate else {
            completionHandler(.performDefaultHandling, nil)
            return
        }
        if let trust = challenge.protectionSpace.serverTrust, let certificate = (SecTrustCopyCertificateChain(trust) as? [SecCertificate])?.first, PGNetwork.hexDigest(SecCertificateCopyData(certificate) as Data) == pinned {
            completionHandler(.useCredential, URLCredential(trust: trust))
        } else {
            completionHandler(.cancelAuthenticationChallenge, nil)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let context = self.take(task) else {
            return
        }
        if let error = error {
            if (error as? URLError)?.code == .cancelled {
                context.completion(.failure(.cancelled))
            } else {
                context.completion(.failure(.network))
            }
            return
        }
        guard let response = task.response as? HTTPURLResponse else {
            context.completion(.failure(.network))
            return
        }
        context.completion(PGNetwork.validate(status: response.statusCode, body: context.body, headers: response.allHeaderFields, request: context.request))
    }
}
