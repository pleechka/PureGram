load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")

# PureGram menu framework: the «PureGram» entry in Settings, root / categories / tabs generated from
# the registry, exteraGram-style rows, previews on the real renderers, search. Sits below SettingsUI
# and PeerInfoScreen (they depend on it) and above ChatListUI (real ChatListItem previews).
# Must never depend on SettingsUI, PeerInfoScreen or TelegramUI (FOUNDATION_SPEC §1.1).
swift_library(
    name = "PGSettingsUI",
    module_name = "PGSettingsUI",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//PureGram/PGCore:PGCore",
        "//PureGram/PGHooks:PGHooks",
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
        "//submodules/AsyncDisplayKit:AsyncDisplayKit",
        "//submodules/Display:Display",
        "//submodules/TelegramCore:TelegramCore",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/TelegramUIPreferences:TelegramUIPreferences",
        "//submodules/AccountContext:AccountContext",
        "//submodules/ItemListUI:ItemListUI",
        # The chats of a list setting (PGMenuPeerList).
        "//submodules/ItemListPeerItem:ItemListPeerItem",
        "//submodules/PresentationDataUtils:PresentationDataUtils",
        "//submodules/AppBundle:AppBundle",
        # Checkboxes of the expandable rows without a master switch (as in ItemListExpandableSwitchItem).
        "//submodules/CheckNode:CheckNode",
        # The slider and the discrete-choice rows (TGPhotoEditorSliderView, as upstream's pickers).
        "//submodules/LegacyComponents:LegacyComponents",
        "//submodules/UIKitRuntimeUtils:UIKitRuntimeUtils",
        # Mini chat on the real wallpaper, with the chat's glass header pills.
        "//submodules/WallpaperBackgroundNode:WallpaperBackgroundNode",
        "//submodules/ComponentFlow:ComponentFlow",
        "//submodules/TelegramUI/Components/GlassBackgroundComponent:GlassBackgroundComponent",
        # The account's emoji status in the mini chat's title pill, hidden with the chat list's
        # «Скрыть эмодзи-статусы» (PGChatListStyleHooks lives in ChatListTitleView).
        "//submodules/TelegramUI/Components/EmojiStatusComponent:EmojiStatusComponent",
        "//submodules/TelegramUI/Components/ChatListTitleView:ChatListTitleView",
        # Mini chat list on real ChatListItem rows.
        "//submodules/ChatListUI:ChatListUI",
        "//submodules/AvatarNode:AvatarNode",
        "//submodules/LocalizedPeerData:LocalizedPeerData",
        "//submodules/TextFormat:TextFormat",
        # Sub-screen headers with an animated sticker.
        "//submodules/AnimatedStickerNode:AnimatedStickerNode",
        "//submodules/TelegramAnimatedStickerNode:TelegramAnimatedStickerNode",
        # Toasts after export / import / reset.
        "//submodules/UndoUI:UndoUI",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# Demo registration: one row of every kind and every preview. Not linked into the normal launch;
# see USAGE.md («Демо») for how the orchestrator enables it for a simulator check.
swift_library(
    name = "PGSettingsUIDemo",
    module_name = "PGSettingsUIDemo",
    srcs = glob([
        "Demo/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        ":PGSettingsUI",
        "//PureGram/PGCore:PGCore",
        "//submodules/Display:Display",
        "//submodules/TelegramPresentationData:TelegramPresentationData",
        "//submodules/ItemListUI:ItemListUI",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# Host (macOS) tests of the menu model's pure parts: the summary of an expandable row without a master
# switch (2026-10-27), only Sources/Model/PGMenuGroupCount.swift (Foundation). Run with
#   ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/PGSettingsUI:PGSettingsUIModelTests
swift_test(
    name = "PGSettingsUIModelTests",
    srcs = [
        "Sources/Model/PGMenuGroupCount.swift",
    ] + glob([
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
)

# Menu assets (the ghost glyph). Must be listed in the app's resources next to
# //submodules/TelegramUI:TelegramUIAssets in Telegram/BUILD (asked of W1-2).
filegroup(
    name = "PGSettingsUIAssets",
    srcs = glob(["Assets/PGSettingsUI.xcassets/**"]),
    visibility = [
        "//visibility:public",
    ],
)
