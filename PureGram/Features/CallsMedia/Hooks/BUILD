load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

# Extension points of the «Calls» zone for the upstream call modules (TelegramCallsUI) that sit BELOW
# PGCallsMedia and do not see PGHooks. Owner: W3-3. The handlers live in PGCallsMedia (and, for the
# masks column of the call overlay, in W3-2's module); an empty point means upstream behaviour.
# Same pattern as //PureGram/Features/Appearance:PGAppearanceSettings (W2-4).
swift_library(
    name = "PGCallsMediaHooks",
    module_name = "PGCallsMediaHooks",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//PureGram/PGCore:PGCore",
        "//PureGram/Features/CallsMedia/CallAudio:PGCallAudio",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/AsyncDisplayKit:AsyncDisplayKit",
        "//submodules/Display:Display",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/TelegramVoip:TelegramVoip",
        "//submodules/AccountContext:AccountContext",
    ],
    visibility = [
        "//visibility:public",
    ],
)
