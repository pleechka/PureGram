load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

swift_library(
    name = "TopMessageReactions",
    module_name = "TopMessageReactions",
    srcs = glob([
        "Sources/**/*.swift",
    ]) + [
        # PURE: own recent reactions point (W2-5)
        "//PureGram/Features/Interface:TopMessageReactionsPointSources",
    ],
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//submodules/SSignalKit/SwiftSignalKit",
        "//submodules/TelegramCore",
        "//submodules/AccountContext",
        "//submodules/ReactionSelectionNode",
        # PURE: hook points
        "//PureGram/PGCore:PGCore",
    ],
    visibility = [
        "//visibility:public",
    ],
)
