load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

# Aggregator of the feature modules: only `register()` calls. TelegramUI depends on it.
# Owner: W1-2; the twelve feature modules are listed once here so nobody edits it in waves 2–4.
swift_library(
    name = "PGFeatures",
    module_name = "PGFeatures",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//PureGram/PGSettingsUI:PGSettingsUI",
        "//PureGram/Features/Shared:PGFeaturesShared",
        "//PureGram/Features/GhostMode:PGGhostMode",
        "//PureGram/Features/AntiDelete:PGAntiDelete",
        "//PureGram/Features/Messages:PGMessages",
        "//PureGram/Features/Appearance:PGAppearance",
        "//PureGram/Features/Interface:PGInterface",
        "//PureGram/Features/Voice:PGVoice",
        "//PureGram/Features/CameraMasks:PGCameraMasks",
        "//PureGram/Features/CallsMedia:PGCallsMedia",
        "//PureGram/Features/Security:PGSecurity",
        "//PureGram/Features/NetworkSpoof:PGNetworkSpoof",
        "//PureGram/Features/Vless:PGVless",
        "//PureGram/Features/ProfileExport:PGProfileExport",
        # W5-SG: Swiftgram-parity features
        "//PureGram/Features/Extras:PGExtras",
        # W7-RD2: «Дата регистрации»
        "//PureGram/Features/RegDate:PGRegDate",
        # OWN1108-C: «Скачивание из TikTok»
        "//PureGram/Features/TikTok:PGTikTok",
        # «Замер плавности»
        "//PureGram/Features/Smoothness:PGSmoothness",
        # The anonymous counter and the creators' screen
        "//PureGram/Features/Usage:PGUsage",
        # «Доступна новая версия»
        "//PureGram/Features/Updates:PGUpdates",
    ],
    visibility = [
        "//visibility:public",
    ],
)
