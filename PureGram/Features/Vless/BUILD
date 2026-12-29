load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")

# Feature module PGVless («VPN по подписке»). Owner: W3-5.
# May depend on everything below TelegramUI; never on TelegramUI or another PG<Feature> module
# (FOUNDATION_SPEC §1.1). The Xray core is NOT a dependency: it is a separate dynamic framework
# opened with dlopen (see README.md), so nothing here links Go code.
swift_library(
    name = "PGVless",
    module_name = "PGVless",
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
        "//PureGram/Features/Shared:PGFeaturesShared",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/Postbox:Postbox",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/Display:Display",
        "//submodules/AsyncDisplayKit:AsyncDisplayKit",
        # Screens: lists, inputs, alerts.
        "//submodules/ItemListUI:ItemListUI",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/AlertUI:AlertUI",
    ],
    visibility = [
        "//visibility:public",
    ],
)

swift_test(
    name = "PGVlessTests",
    srcs = [
        "Sources/Core/PGXrayConfig.swift",
        "Sources/Model/PGVlessModel.swift",
        "Sources/Parsing/PGVlessParsers.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)

# The Telegram app's ipa_post_processor (one line in Telegram/BUILD, requests/W3-5.md): copies the
# prebuilt PGXrayCore.framework slice into Frameworks/ before signing. The slices are outputs of
# Core/build-core.sh and are not committed; with none built the script does nothing.
genrule(
    name = "EmbedXrayCore",
    srcs = [
        "Core/make-embed-script.sh",
    ] + glob([
        "Core/build/*/PGXrayCore.framework.zip",
    ], allow_empty = True),
    outs = [
        "EmbedXrayCore.sh",
    ],
    cmd_bash = "bash $(location Core/make-embed-script.sh) $@ $(SRCS)",
    executable = True,
    visibility = [
        "//Telegram:__pkg__",
    ],
)
