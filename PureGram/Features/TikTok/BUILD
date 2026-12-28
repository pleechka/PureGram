load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

# Feature module PGTikTok: a TikTok post downloaded by its link, without the watermark (OWN1108-C).
# May depend on everything below TelegramUI; never on TelegramUI or another PG<Feature> module
# (FOUNDATION_SPEC §1.1). PGExtrasHooks is a points library (the link menu), not the PGExtras module.
swift_library(
    name = "PGTikTok",
    module_name = "PGTikTok",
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
        # «Скачать без водяного знака» in a link's long-press menu (PGExtrasUIHooks.linkActions).
        "//PureGram/Features/Extras:PGExtrasHooks",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/AsyncDisplayKit:AsyncDisplayKit",
        "//submodules/Display:Display",
        "//submodules/Postbox:Postbox",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        # The strip goes under the chat's header panels (pinned message), found by their view type.
        "//submodules/TelegramUI/Components/HeaderPanelContainerComponent:HeaderPanelContainerComponent",
        # The status panel in Telegram's look: a glass capsule and Telegram's round download status (2026-11-09).
        "//submodules/ComponentFlow:ComponentFlow",
        "//submodules/TelegramUI/Components/GlassBackgroundComponent:GlassBackgroundComponent",
        "//submodules/RadialStatusNode:RadialStatusNode",
    ],
    visibility = [
        "//visibility:public",
    ],
)
