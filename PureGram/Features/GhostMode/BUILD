load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

# Feature module PGGhostMode. Owner: W2-1 (from wave 2 on this BUILD belongs to the owner).
# May depend on everything below TelegramUI; never on TelegramUI or another PG<Feature> module
# (FOUNDATION_SPEC §1.1).
swift_library(
    name = "PGGhostMode",
    module_name = "PGGhostMode",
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
        # Explicit read receipts and "offline" (HOOKS.md: «Прочитать на сервере» is the zone's own request).
        "//submodules/MtProtoKit:MtProtoKit",
        # Exception screens, menu items, toasts and alerts.
        "//submodules/ItemListUI:ItemListUI",
        "//submodules/ItemListPeerItem:ItemListPeerItem",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/AlertUI:AlertUI",
        "//submodules/ContextUI:ContextUI",
        "//submodules/AppBundle:AppBundle",
        "//submodules/UndoUI:UndoUI",
        "//submodules/LocalizedPeerData:LocalizedPeerData",
        "//submodules/TelegramStringFormatting:TelegramStringFormatting",
        # The «when?» tooltip in the Settings header (OWN1108-B item 8).
        "//submodules/TooltipUI:TooltipUI",
        # The start and the end of the schedule.
        "//submodules/TelegramUI/Components/ChatTimerScreen:ChatTimerScreen",
        "//submodules/TextFormat:TextFormat",
        # PGChatListHooks (preview text of chats whose last message is hidden) compile into ChatListUI.
        "//submodules/ChatListUI:ChatListUI",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# What iOS can ask PureGram for (Focus filter, Shortcuts). A module of its own, linked into the app's executable
# (//Telegram:Telegram, `app_intents`): iOS finds intents through the metadata of the app itself, and nothing in
# the code refers to them (`alwayslink`). AppIntents starts with iOS 16.
swift_library(
    name = "PureGramIntents",
    module_name = "PureGramIntents",
    srcs = [
        "Intents/PureGramIntents.swift",
    ],
    copts = [
        "-warnings-as-errors",
    ],
    linkopts = [
        "-Wl,-weak_framework,AppIntents",
    ],
    alwayslink = True,
    visibility = [
        "//Telegram:__pkg__",
    ],
)

filegroup(
    name = "PureGramIntentStrings",
    srcs = glob(["Intents/*.lproj/PureGramIntents.strings"]),
    visibility = [
        "//Telegram:__pkg__",
    ],
)
