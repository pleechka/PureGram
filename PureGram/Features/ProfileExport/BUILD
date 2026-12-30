load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")

# Feature module PGProfileExport: PureGram's nick badge, fake gifts, chat export. Owner: W4-1.
# May depend on everything below TelegramUI; never on TelegramUI or another PG<Feature> module
# (FOUNDATION_SPEC §1.1).
swift_library(
    name = "PGProfileExport",
    module_name = "PGProfileExport",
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
        ":PGNickBadgeSlot",
        "//PureGram/Features/Usage:PGServerAccess",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/Postbox:Postbox",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/TelegramUIPreferences:TelegramUIPreferences",
        "//submodules/Display:Display",
        "//submodules/AsyncDisplayKit:AsyncDisplayKit",
        # Screens: lists, inputs, alerts, toasts, context menus.
        "//submodules/ItemListUI:ItemListUI",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/AlertUI:AlertUI",
        "//submodules/UndoUI:UndoUI",
        "//submodules/ContextUI:ContextUI",
        # «Локальные звёзды»: the amount is typed into a prompt.
        "//submodules/PromptUI:PromptUI",
        "//submodules/AppBundle:AppBundle",
        # Badge slot in chat list rows (ChatListItemNode.titleNode) and the profile header
        # (ComponentHostView icons next to the name).
        "//submodules/ChatListUI:ChatListUI",
        "//submodules/ComponentFlow:ComponentFlow",
        # Names (displayTitle) and service message texts in bulletins, editors and the export.
        "//submodules/LocalizedPeerData:LocalizedPeerData",
        "//submodules/TelegramStringFormatting:TelegramStringFormatting",
        # Fake gifts: the gift screen's menu point (PGGiftViewHooks).
        "//submodules/TelegramUI/Components/Gifts/GiftViewScreen:GiftViewScreen",
        # Fake gifts: tiles as the profile's «Gifts» tab draws them, in the list and the catalog.
        "//submodules/TelegramUI/Components/Gifts/GiftItemComponent:GiftItemComponent",
        # Chat export: the archive.
        "//third-party/ZipArchive:ZipArchive",
        "//submodules/TinyThumbnail:TinyThumbnail",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# The slot next to a name where the nick badge is drawn: a provider point and one view. Light on
# purpose — ChatTitleView, ContactsPeerItem and PeerListItemComponent depend on it, so it must stay
# below all of them (PGCore, TelegramCore, AccountContext, Display only).
swift_library(
    name = "PGNickBadgeSlot",
    module_name = "PGNickBadgeSlot",
    srcs = glob([
        "BadgeSlot/Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//PureGram/PGCore:PGCore",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/AccountContext:AccountContext",
        "//submodules/Display:Display",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# The gift screen's menu point (PGGiftViewHooks), compiled INTO GiftViewScreen: it reads
# GiftViewScreen.Subject's internal `arguments`.
filegroup(
    name = "GiftViewScreenHookSources",
    srcs = glob([
        "GiftViewHooks/*.swift",
    ]),
    visibility = [
        "//submodules/TelegramUI/Components/Gifts/GiftViewScreen:__pkg__",
    ],
)

swift_test(
    name = "PGNickBadgeTests",
    srcs = [
        "Sources/NickBadge/PGNickBadgeUsers.swift",
    ] + glob([
        "NickBadgeTests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)

swift_test(
    name = "PGChatToolsTests",
    srcs = [
        "Sources/ChatTools/PGChatToolsModel.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)
