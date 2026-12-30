load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")
load("@rules_cc//cc:objc_library.bzl", "objc_library")

# Feature module PGSmoothness: «Замер плавности» — which frames were late, on which screen, after which
# gesture, and what the main thread was doing then. Off until the user starts it. May depend on
# everything below TelegramUI; never on TelegramUI or another PG<Feature> module.
swift_library(
    name = "PGSmoothness",
    module_name = "PGSmoothness",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        ":PGSmoothnessSampler",
        "//PureGram/PGCore:PGCore",
        "//PureGram/PGHooks:PGHooks",
        "//PureGram/PGSettingsUI:PGSettingsUI",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/Display:Display",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/ItemListUI:ItemListUI",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/CrashReporting:CrashReporting",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# The main thread's stacks while it holds up a frame. C: the thread is suspended while its stack is read.
objc_library(
    name = "PGSmoothnessSampler",
    enable_modules = True,
    module_name = "PGSmoothnessSampler",
    srcs = [
        "Sampler/Sources/PGSmoothnessSampler.m",
    ],
    hdrs = [
        "Sampler/PublicHeaders/PGSmoothnessSampler/PGSmoothnessSampler.h",
    ],
    includes = [
        "Sampler/PublicHeaders",
    ],
    copts = [
        "-Werror",
    ],
    sdk_frameworks = [
        "Foundation",
    ],
)

# The rules of the measurement, on a Mac.
swift_test(
    name = "PGSmoothnessTests",
    srcs = [
        "Sources/PGSmoothnessModel.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)
