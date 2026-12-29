package org.puregram.shell;

import org.puregram.core.Setting;

public final class ShellSettings {

    public static final Setting.Bool compactList = flag("chatList.compact");
    public static final Setting.Str rowScale = new Setting.Str("interface.chatList.rowScale", "100", false);
    public static final Setting.Str avatarScale = new Setting.Str("interface.chatList.avatarScale", "100", false);
    public static final Setting.Bool hideEmojiStatus = flag("chatList.hideEmojiStatus");
    public static final Setting.Bool senderAvatars = flag("chatList.senderAvatars");
    public static final Setting.Bool hidePreview = flag("chatList.hidePreview");
    public static final Setting.Str hidePreviewScope = new Setting.Str("interface.chatList.hidePreviewScope", "all", false);
    public static final Setting.LongSet hidePreviewPeers = new Setting.LongSet("interface.chatList.hidePreviewPeers", true);
    public static final Setting.Bool hideStories = flag("chatList.hideStories");
    public static final Setting.Bool hideStoryRings = flag("chatList.hideStoryRings");
    public static final Setting.Bool hideProxySponsor = flag("chatList.hideProxySponsor");
    public static final Setting.Bool hideConnectionText = flag("chatList.hideConnectionText");
    public static final Setting.Bool hideSearchField = flag("chatList.hideSearchField");
    public static final Setting.Bool searchById = new Setting.Bool("interface.chatList.searchById", true);

    public static final Setting.Str avatarCorners = new Setting.Str("interface.avatars.corners", "0", false);
    public static final Setting.Bool roundInForums = flag("avatars.roundInForums");
    public static final Setting.Str storyRingColor = new Setting.Str("interface.avatars.storyRingColor", "", false);

    public static final Setting.Bool hideAllChats = flag("folders.hideAllChats");
    public static final Setting.Bool compactFolders = flag("folders.compactTabs");
    public static final Setting.Str allChatsTitle = new Setting.Str("interface.folders.allChatsTitle", "default", false);
    public static final Setting.Bool rememberLastFolder = flag("folders.rememberLast");
    public static final Setting.Int lastFolder = new Setting.Int("interface.folders.lastFolder", 0, true);
    public static final Setting.Json folderIcons = new Setting.Json("interface.folders.icons", true);
    public static final Setting.Bool foldersAtBottom = flag("folders.atBottom");
    public static final Setting.Bool folderIconsOnly = flag("folders.iconsOnly");
    public static final Setting.Int folderBarHeight = new Setting.Int("interface.folders.barHeightOffset", 0, false);

    public static final Setting.Str tabOrder = new Setting.Str("interface.tabBar.order", "", false);
    public static final Setting.Json tabTitles = new Setting.Json("interface.tabBar.titles", false);
    public static final Setting.Str hiddenTabs = new Setting.Str("interface.tabBar.hidden", "", false);
    public static final Setting.Bool hideTabTitles = flag("tabBar.hideTitles");
    public static final Setting.Bool tabBarSearch = flag("tabBar.search");
    public static final Setting.Bool wideTabBar = flag("tabBar.wide");
    public static final Setting.Bool hideTabBar = flag("tabBar.hide");
    public static final Setting.Int tabBarHeight = new Setting.Int("interface.tabBar.heightOffset", 0, false);
    public static final Setting.Int tabBarLift = new Setting.Int("interface.tabBar.bottomOffset", 0, false);

    public static final Setting.Int inputLift = new Setting.Int("interface.inputBar.lift", 0, false);
    public static final Setting.Int inputLeft = new Setting.Int("interface.inputBar.left", 0, false);
    public static final Setting.Int inputRight = new Setting.Int("interface.inputBar.right", 0, false);
    public static final Setting.Bool characterCounter = flag("inputBar.characterCounter");
    public static final Setting.Bool formattingToolbar = flag("inputBar.formattingToolbar");
    public static final Setting.Bool autoFormatting = flag("inputBar.autoFormatting");
    public static final Setting.Str autoFormattingStyle = new Setting.Str("interface.inputBar.autoFormattingStyle", "bold", false);
    public static final Setting.Bool emojiTabFirst = flag("inputBar.emojiTabFirst");

    public static final Setting.Bool typing = flag("typingAnimation.enabled");
    public static final Setting.Str typingPreset = new Setting.Str("interface.typingAnimation.preset", "wave", false);
    public static final Setting.Int typingIntensity = new Setting.Int("interface.typingAnimation.intensity", 55, false);
    public static final Setting.Int typingSpeed = new Setting.Int("interface.typingAnimation.speed", 55, false);
    public static final Setting.Int typingScale = new Setting.Int("interface.typingAnimation.scale", 45, false);
    public static final Setting.Int typingOffset = new Setting.Int("interface.typingAnimation.offset", 45, false);
    public static final Setting.Int typingGlow = new Setting.Int("interface.typingAnimation.glow", 55, false);

    public static final Setting.Bool buttons = flag("bindButtons.enabled");
    public static final Setting.Str hiddenButtons = new Setting.Str("interface.bindButtons.hidden", "", false);
    public static final Setting.Json buttonPositions = new Setting.Json("interface.bindButtons.positions", false);
    public static final Setting.Int buttonWidth = new Setting.Int("interface.bindButtons.width", 40, false);
    public static final Setting.Int buttonHeight = new Setting.Int("interface.bindButtons.height", 40, false);

    public static final Setting.Bool reactions = flag("customReactions.enabled");
    public static final Setting.Json reactionList = new Setting.Json("interface.customReactions.list", false);
    public static final Setting.Bool appendReactions = flag("customReactions.appendStandard");

    public static final Setting.Str hiddenSettings = new Setting.Str("interface.settingsTab.hidden", "", false);
    public static final Setting.Str settingsOrder = new Setting.Str("interface.settingsTab.order", "", false);
    public static final Setting.Json shortcuts = new Setting.Json("interface.settingsTab.shortcuts", true);

    static {
        lastFolder.exported = false;
        folderIcons.exported = false;
    }

    private ShellSettings() {
    }

    private static Setting.Bool flag(String key) {
        return new Setting.Bool("interface." + key, false);
    }
}
