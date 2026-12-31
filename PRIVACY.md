# Privacy / Конфиденциальность

## English

PureGram talks to Telegram's servers as the official app does; Telegram's
[privacy policy](https://telegram.org/privacy) applies to that. PureGram's own server has two jobs that are
not linked to each other: the anonymous counter and the list of badges.

**The anonymous counter**, on by default, tells PureGram's creators how many people use the app. While the app is open
it sends every two minutes, and once when you leave it: a random number made for this installation, the build of
PureGram, the iOS or Android version, the phone model and the language of the app. The counter never gets your account,
phone number, name, chats or contacts. The server keeps a hash of the random number and the dates of the first and the
last visit, does not write down IP addresses, and deletes installations that were not seen for 400 days. While an
MTProto proxy is on nothing is sent. To turn the counter off: **Settings → PureGram → More → PureGram settings →
Anonymous counter**; the random number is erased then. The server's code is in [server/stats](server/stats).

**The list of badges** shows the PureGram badge beside the names of everyone who uses the app. For each account logged
in on the device the app sends, once a day and when you log out, a code made from your Telegram ID and a random number
of this session. **The list is public, and the code can be turned back into the ID**: anyone can find out that an
account uses PureGram. Your phone number, name, chats and contacts are not sent. You are in the list while the account
has at least one PureGram session; logging out removes the session, and one that is silent for 90 days is deleted. The
app loads the whole list every 15 minutes, so the server does not learn whose profiles and chats you open. While an
MTProto proxy is on nothing is sent. To leave the list: **Settings → PureGram → Appearance → Profile & Settings → Show
My Badge to Others**, on each device.

Kept messages, edit history, people's earlier names and photos, your notes about them, filters and settings stay on
your device. Anyone who can open the app or a backup of the device can read them.

After a crash PureGram offers to send a report. On an iPhone iOS makes it: the phone model, the iOS version, the build
and the places in the code where the app closed. On Android the app writes it itself, also when it stopped responding:
the maker and model of the phone, the Android version, the build, the time, the reason named by the system and the
functions that were running. PureGram puts no messages or contacts into it. The report stays on the device until you
choose whom to send it to.

The smoothness test, off by default, writes down late frames: their time and length, the names of the app's screens and
functions, the phone model and the iOS version. There are no names, chats or messages in it. The report leaves the
device only when you share it yourself.

Other services are contacted only for these features:

| Feature | Where to | What is sent |
| --- | --- | --- |
| Google translator, if you choose it | translate.googleapis.com | the text you translate |
| Voice transcription and subtitles without Premium | Apple | the audio, when the language has no model on the device |
| Camera masks | ghostpixel.win (a third-party catalog) | a request for the catalog and for the masks you download |
| The anonymous counter, on by default | PureGram's server | a random number, the build, the iOS or Android version, the model, the language |
| PureGram badges beside names, on by default | PureGram's server | a code made from your Telegram ID, a random number, a request for the list |
| Badges of PureGram's team and friends, on by default | raw.githubusercontent.com (this repository) | a request for the list, at most twice a day |
| News of a new version, on by default | raw.githubusercontent.com (this repository) | a request for the list of versions, at most once an hour |
| TikTok downloads, off by default | tiktok.com | the link |
| Built-in proxies (VLESS, VMess, Trojan, Shadowsocks), off by default | the server and subscription address you enter | the subscription request, then Telegram's traffic |

Every such service also sees your IP address. Links, bots and mini apps you open are contacted as in the official app.

## Русский

С серверами Telegram PureGram общается так же, как официальное приложение; к этому относится
[политика конфиденциальности](https://telegram.org/privacy) Telegram. Свой сервер у PureGram занят двумя
делами, которые между собой не связаны: анонимным счётчиком и списком значков.

**Анонимный счётчик**, по умолчанию включённый, показывает создателям PureGram, сколько людей пользуется приложением.
Пока приложение открыто, оно раз в две минуты и ещё раз при выходе отправляет случайный номер этой установки, номер
сборки PureGram, версию iOS или Android, модель телефона и язык приложения. Аккаунт, номер телефона, имя, чаты и
контакты счётчик не получает никогда. Сервер хранит хеш случайного номера и даты первого и последнего посещения,
IP-адреса не записывает, а установки, которых не было 400 дней, удаляет. Пока включён MTProto-прокси, ничего не
отправляется. Выключить счётчик: **Настройки → PureGram → Ещё → Настройки PureGram → Анонимный счётчик**; случайный
номер при этом стирается. Код сервера лежит в [server/stats](server/stats).

**Список значков** показывает значок PureGram у имён всех, кто пользуется приложением. Для каждого аккаунта на
устройстве приложение раз в сутки и при выходе из аккаунта отправляет код, вычисленный из вашего ID в Telegram, и
случайный номер этого сеанса. **Список открытый, и по коду можно восстановить ID**: любой может узнать, что аккаунт
пользуется PureGram. Номер телефона, имя, чаты и контакты не отправляются. Вы в списке, пока в аккаунте есть хотя бы
один сеанс PureGram: при выходе сеанс удаляется, а тот, что молчит 90 дней, стирается сам. Приложение раз в 15 минут
загружает список целиком, поэтому сервер не знает, чьи профили и чаты вы открываете. Пока включён MTProto-прокси, ничего
не отправляется. Убрать себя из списка: **Настройки → PureGram → Оформление → Профиль и Настройки → Показывать мой
значок другим**, на каждом устройстве.

Сохранённые сообщения, история правок, прежние имена и фото людей, ваши заметки о них, фильтры и настройки остаются на
вашем устройстве. Прочитать их может каждый, кто откроет приложение или резервную копию устройства.

После вылета PureGram предложит отправить отчёт. На iPhone его составляет iOS: модель телефона, версия iOS, сборка и
места в коде, где приложение закрылось. На Android его пишет само приложение, в том числе когда оно зависло:
производитель и модель телефона, версия Android, сборка, время, причина, которую назвала система, и функции, которые
выполнялись. Сообщений и контактов PureGram туда не добавляет. Отчёт остаётся на устройстве, пока вы сами не выберете,
кому его отправить.

Замер плавности, по умолчанию выключенный, записывает опоздавшие кадры: их время и длину, названия экранов и функций
программы, модель телефона и версию iOS. Имён, чатов и сообщений в нём нет. Отчёт покидает устройство, только когда вы
сами им поделитесь.

К другим сервисам приложение обращается только ради этих функций:

| Функция | Куда | Что отправляется |
| --- | --- | --- |
| Переводчик Google, если вы его выбрали | translate.googleapis.com | переводимый текст |
| Расшифровка голосовых и субтитры без Premium | Apple | звук, если для языка нет модели на устройстве |
| Маски для камеры | ghostpixel.win (сторонний каталог) | запрос каталога и масок, которые вы скачиваете |
| Анонимный счётчик, по умолчанию включён | сервер PureGram | случайный номер, сборка, версия iOS или Android, модель, язык |
| Значки PureGram у имён, по умолчанию включены | сервер PureGram | код, вычисленный из вашего ID в Telegram, случайный номер, запрос списка |
| Значки команды и друзей PureGram, по умолчанию включены | raw.githubusercontent.com (этот репозиторий) | запрос списка, не чаще двух раз в день |
| Сообщения о новой версии, по умолчанию включены | raw.githubusercontent.com (этот репозиторий) | запрос списка версий, не чаще раза в час |
| Загрузка из TikTok, по умолчанию выключена | tiktok.com | ссылка |
| Встроенные прокси (VLESS, VMess, Trojan, Shadowsocks), по умолчанию выключены | сервер и адрес подписки, которые вы укажете | запрос подписки, затем трафик Telegram |

Каждый такой сервис видит и ваш IP-адрес. Ссылки, боты и мини-приложения открываются так же, как в официальном
приложении.
