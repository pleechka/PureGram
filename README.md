<p align="center"><img src="docs/images/puregram.png" width="128" alt="PureGram icon"></p>

<h1 align="center">PureGram</h1>

<p align="center">A fork of Telegram for iOS and Android with ghost mode, saved deleted messages, built-in proxies and hundreds of settings.</p>

<p align="center">
  <a href="#installing"><img src="docs/images/ios.svg" height="40" alt="iOS"></a>&nbsp;
  <a href="https://github.com/pleechka/PureGram/tree/android"><img src="docs/images/android.svg" height="40" alt="Android"></a>
</p>

<p align="center"><b>English</b> · <a href="README.ru.md">Русский</a></p>

PureGram is a fork of the official Telegram for two platforms. It works with your usual account and chats. It is an
unofficial client and is not affiliated with Telegram.

| Platform | Based on | Code |
| --- | --- | --- |
| **iOS**: iPhone and iPad | [Telegram for iOS](https://github.com/TelegramMessenger/Telegram-iOS) 13.5 | this branch |
| **Android**, test builds for now | [Telegram for Android](https://github.com/DrKLO/Telegram) 13.4.6 | the branch [android](https://github.com/pleechka/PureGram/tree/android) |

News: the channel [@PureGramChannel](https://t.me/PureGramChannel).

## What PureGram can do

Everything is in **Settings → PureGram**. Most of it is off until you turn it on. The list is of the
iPhone version; Android has most of the same.

### 🔥 The best of it

| | |
| --- | --- |
| 👻 **Stay invisible** | Read messages and watch stories without a mark, hide "online" and "typing". Ghost mode turns on with one switch, by schedule, with a Focus or only in chosen chats. |
| 🗑 **Keep what was deleted** | Deleted messages stay in the chat with a mark, edited ones show their earlier versions, disappearing media does not disappear. All of it is in one feed with search and filters. |
| 🛰 **Connect through your own proxy** | VLESS, VMess, Trojan and Shadowsocks inside the app: paste a link or a subscription, no separate VPN needed. |
| 🎭 **Change your voice and face** | Another voice in voice messages, video messages and calls while you record, masks on the front camera, an anonymous mode with one switch. |
| 📊 **Take a chat apart** | Statistics: who writes what and when. Finding a message by ID. Finding and deleting repeated photos and videos. |
| 🔒 **Hide what is private** | A passcode for chosen chats, a secret folder, an empty screen on screenshots and broadcasts. |
| 🚫 **Live without ads** | No sponsored posts anywhere: channels, bots, videos, search. |
| 🎨 **Look your own way** | 22 app icons, your own folder icons, fonts, bubble shapes, liquid glass, a black theme. |

<p align="center"><img src="docs/images/icons.png" width="690" alt="Some of the PureGram icons"></p>

### The full list

**👻 Ghost mode**
- keeps back "online", "typing", read marks and story views;
- exceptions by chat and folder, your own set of visible statuses;
- turns on by time, with a Focus, from Shortcuts, always in chosen chats;
- read a chat on your device only, or mark it read honestly when you reply;
- a sending delay that keeps you offline; "always online";
- hides messages of people you blocked in groups.

**🗑 Deleted messages and history**
- deleted messages with their media, in secret chats too, and the edit history;
- the "Deleted messages" feed: search, filters, sorting, auto-clear;
- incoming media with a timer and "view once" is kept;
- "While you were away", a summary after a break;
- "Contact card": a person's earlier names, usernames and photos, and your note about them.

**💬 Chats**
- chat tools: statistics, finding a message by ID, clearing repeated photos and videos;
- no empty "X joined Telegram" chats;
- selecting every message between two marked ones, forwarding more than 100 at once;
- a message filter by words, regular expressions and authors;
- bookmarks, export of a chat or the whole account to HTML and JSON;
- as many pinned chats as you like;
- your own message menu: which items it has and in which order;
- notifications: separate rules for mentions, replies and pinned messages.

**✍️ Sending**
- renaming files before sending;
- forwarding remembers "Hide name" and "Hide caption";
- translation before sending, sending without sound, sending with Return;
- word replacement, anti-caps, automatic formatting, a character counter, a formatting bar;
- unlimited favourite stickers, stickers without a link to their set;
- the AI button can be removed from the input field;
- a TikTok video without a watermark instead of its link.

**📷 Media and calls**
- a weak network mode: fewer downloads at once, media on tap, lighter photos;
- faster downloads and uploads, photos up to 2560 px, a choice of quality;
- a voice changer with presets and your own voice;
- masks for video messages and calls, a gallery video as a video message, 60 frames per second;
- video subtitles with translation, voice transcription;
- call recording, sounds in calls, a silent microphone mute, connection statistics.

**🎨 Appearance**
- your own folder icons: a symbol, an emoji or a picture;
- 22 PureGram icons next to Telegram's own;
- font, bubbles, liquid glass, an AMOLED theme, snowfall;
- the chat list: avatar shape and size, row height, folders at the bottom, a compact view;
- the tab bar and the input field: order, titles, size, places of the buttons;
- seconds in the time, exact "last seen", the registration date, the data center;
- a PureGram badge beside the names of everyone who uses it, visual gifts in your profile.

**🛡 Privacy and network**
- VLESS, VMess, Trojan and Shadowsocks proxies with links, subscriptions and server pings;
- a passcode for chats and a secret folder with Face ID, Touch ID or a code;
- streamer mode, a chat hidden on screenshots;
- another phone number on your screen, the IP and api_id of your sessions;
- the passcode at every launch and more auto-lock choices.

**➕ And more**
- no ads and no offers to buy Premium;
- a choice of translators: Telegram, Google or the system's, translation of text on photos;
- local Premium: the look only, the server turns nothing paid on;
- a smoothness test with a detailed report;
- settings export, import and search; English, Russian, Ukrainian and Arabic.

The app icon is chosen in **Settings → Appearance**, at the bottom. A folder's icon: press and hold the folder.

PureGram counts anonymously how many people use it, and keeps a public list of accounts that use it for the badges beside
names. What exactly is sent and how to turn either off is in [PRIVACY.md](PRIVACY.md).

## Installing

This is about the iPhone; for Android see [its own page](https://github.com/pleechka/PureGram/tree/android#readme).

Build the app from this repository (below) and install the IPA with Sideloadly or AltStore, which sign it with your
Apple ID. With a free Apple ID the app has to be signed again every 7 days and gets no push notifications.

### Building on GitHub

1. Fork the repository and get your own `api_id` and `api_hash` at [my.telegram.org](https://my.telegram.org).
2. Add them to the repository's Actions secrets as `TELEGRAM_API_ID` and `TELEGRAM_API_HASH`.
3. Run **Actions → Build PureGram IPA**. The IPA appears in a draft release, which only people who can write to the
   repository see. The keys can be read out of an IPA, so do not publish it.

The counter of users, the badges of other users and the admin menu need a server of your own: [server/stats](server/stats/README.md). Without it the
app sends nothing.

The draft also holds the names of the build's functions (`…-symbols.zip`). With them
`PureGram/Features/Smoothness/Tools/read-report.py` explains a report of the smoothness test
(**Settings → PureGram → PureGram settings → Smoothness test**): which screens stutter and in which code.

### Building on a Mac

`build-system/PGBuild.sh` builds for the simulator, `build-system/PGBuildRelease.sh` for a device; both describe what
they need at the top.

## Good to know

- Telegram's [API terms](https://core.telegram.org/api/terms) forbid some of this, such as hiding read marks and ads or
  keeping self-destructing media. Telegram may limit an `api_id` or an account that uses such a client.
- What the app sends and where: [PRIVACY.md](PRIVACY.md).

## License

GNU GPL version 2, see [LICENSE](LICENSE). The code is based on [Telegram for iOS](https://github.com/TelegramMessenger/Telegram-iOS)
and [Ghostgram](https://github.com/ichmagmaus111/ghostgram), changed since December 2026.
