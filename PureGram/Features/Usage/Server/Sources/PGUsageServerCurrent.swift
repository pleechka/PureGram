import PGUsageConfig

extension PGUsageServer {
    /// nil: built without a server.
    public static let current = PGUsageServer(setting: PGUsageServerSetting())
}
