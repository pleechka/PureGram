<p align="center"><img src="docs/images/puregram.png" width="128" alt="PureGram icon"></p>

<h1 align="center">PureGram</h1>

<p align="center">A fork of Telegram for iPhone and iPad with ghost mode, saved deleted messages and a lot more to set up.</p>

<p align="center"><b>English</b> · <a href="README.ru.md">Русский</a></p>

PureGram is a fork of the official [Telegram for iOS](https://github.com/TelegramMessenger/Telegram-iOS), now on
version 13.5. It works with your usual account and chats. It is an unofficial client and is not affiliated with Telegram.

News: the channel [@PureGramChannel](https://t.me/PureGramChannel).

## Features

Everything is in **Settings → PureGram**; most of it is off until you turn it on.

| | |
| --- | --- |
| **Ghost mode** | Read messages and watch stories without a mark, hide "online" and "typing", with exceptions by chat. The switch is right on the main Settings screen. It can turn on by schedule, in chosen chats or together with a Focus. |
| **Deleted messages** | Everything deleted in your chats in one feed that looks like a chat: text, photos, videos, video messages, voice, view-once media. With search, filters, sorting and auto-clear. |
| **History** | Deleted messages stay in their chat with a mark, edited ones keep their earlier versions. |
| **While you were away** | A summary after a break: who deleted, edited or changed their name and photo. |
| **Contact card** | A person's earlier names, usernames and photos, and your note about them. |
| **Message filter** | By words, regular expressions and authors; what matches is dimmed or hidden. |
| **Streamer mode** | The app is empty on screenshots, recordings and broadcasts. |
| **Chat lock** | A passcode for chosen chats, or for all of them. |
| **Appearance** | 22 PureGram icons next to Telegram's own, fonts, chat and profile options. |
| **Sending** | A delay before sending, sending without sound, translation before sending. |
| **Also** | No ads from the start, a PureGram badge beside your name, a choice of translators, chat export, bookmarks, local Premium (the look only: the server turns nothing paid on). |

<p align="center"><img src="docs/images/icons.png" width="690" alt="Some of the PureGram icons"></p>

The icon is chosen in **Settings → Appearance**, at the bottom.

## Installing

Build the app from this repository (below) and install the IPA with Sideloadly or AltStore, which sign it with your
Apple ID. With a free Apple ID the app has to be signed again every 7 days and gets no push notifications.

### Building on GitHub

1. Fork the repository and get your own `api_id` and `api_hash` at [my.telegram.org](https://my.telegram.org).
2. Add them to the repository's Actions secrets as `TELEGRAM_API_ID` and `TELEGRAM_API_HASH`.
3. Run **Actions → Build PureGram IPA**. The IPA appears in a draft release, which only people who can write to the
   repository see. The keys can be read out of an IPA, so do not publish it.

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
