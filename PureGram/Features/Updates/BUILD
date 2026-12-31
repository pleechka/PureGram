load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")

# Feature module PGUpdates: tells that a newer build of PureGram is out (updates.json in the repository).
swift_library(
    name = "PGUpdates",
    module_name = "PGUpdates",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//PureGram/PGCore:PGCore",
        "//PureGram/PGHooks:PGHooks",
        "//PureGram/PGSettingsUI:PGSettingsUI",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/Display:Display",
        "//submodules/AccountContext:AccountContext",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
    ],
    visibility = [
        "//visibility:public",
    ],
)

swift_test(
    name = "PGUpdatesTests",
    srcs = [
        "Sources/PGUpdatesModel.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)
