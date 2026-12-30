load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")
load("@rules_cc//cc:objc_library.bzl", "objc_library")
load(
    "@build_configuration//:variables.bzl",
    "puregram_usage_server",
)

# Feature module PGUsage: the anonymous counter of PureGram's users (server/stats) and the creators' screen with
# its numbers. Without a server in the build's settings the module does nothing and shows nothing.
swift_library(
    name = "PGUsage",
    module_name = "PGUsage",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        ":PGServerAccess",
        "//PureGram/PGCore:PGCore",
        "//PureGram/PGSettingsUI:PGSettingsUI",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/Display:Display",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/ItemListUI:ItemListUI",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/Utils/DeviceModel:DeviceModel",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# The address of PureGram's server: for the counter and for the badges (PGProfileExport).
swift_library(
    name = "PGServerAccess",
    module_name = "PGServerAccess",
    srcs = glob([
        "Server/Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        ":PGUsageConfig",
    ],
    visibility = [
        "//PureGram:__subpackages__",
    ],
)

objc_library(
    name = "PGUsageConfig",
    enable_modules = True,
    module_name = "PGUsageConfig",
    srcs = [
        "Config/Sources/PGUsageConfig.m",
    ],
    hdrs = [
        "Config/PublicHeaders/PGUsageConfig/PGUsageConfig.h",
    ],
    includes = [
        "Config/PublicHeaders",
    ],
    copts = [
        "-Werror",
        "-DPG_USAGE_SERVER=\\\"{}\\\"".format(puregram_usage_server),
    ],
    sdk_frameworks = [
        "Foundation",
    ],
)

swift_test(
    name = "PGUsageTests",
    srcs = [
        "Server/Sources/PGUsageServer.swift",
        "Sources/PGUsageModel.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)
