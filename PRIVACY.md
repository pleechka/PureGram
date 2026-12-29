# Privacy / Конфиденциальность

## English

PureGram talks to Telegram's servers as the official app does; Telegram's
[privacy policy](https://telegram.org/privacy) applies to that. PureGram's own server has one job: the anonymous counter.

**The anonymous counter**, on by default, tells PureGram's creators how many people use the app. While the app is open
it sends every two minutes, and once when you leave it: a random number made for this installation, the build of
PureGram, the iOS version, the phone model and the language of the app. Your account, phone number, name, chats and
contacts are never sent. The server keeps a hash of the random number and the dates of the first and the last visit,
does not write down IP addresses, and deletes installations that were not seen for 400 days. While an MTProto proxy is
on nothing is sent. To turn the counter off: **Settings → PureGram → More → PureGram settings → Anonymous counter**; the
random number is erased then. The server's code is in [server/stats](server/stats).

Kept messages, edit history, people's earlier names and photos, your notes about them, filters and settings stay on
your device. Anyone who can open the app or a backup of the device can read them.

The smoothness test, off by default, writes down late frames: their time and length, the names of the app's screens and
functions, the phone model and the iOS version. There are no names, chats or messages in it. The report leaves the
device only when you share it yourself.

Other services are contacted only for these features:

| Feature | Where to | What is sent |
| --- | --- | --- |
| Google translator, if you choose it | translate.googleapis.com | the text you translate |
| Voice transcription and subtitles without Premium | Apple | the audio, when the language has no model on the device |
| Camera masks | ghostpixel.win (a third-party catalog) | a request for the catalog and for the masks you download |
| The anonymous counter, on by default | PureGram's server | a random number, the build, the iOS version, the model, the language |
| PureGram badges beside names, on by default | raw.githubusercontent.com (this repository) | a request for the badge list, at most twice a day |
| TikTok downloads, off by default | tiktok.com | the link |
| Built-in proxies (VLESS, VMess, Trojan, Shadowsocks), off by default | the server and subscription address you enter | the subscription request, then Telegram's traffic |

Every such service also sees your IP address. Links, bots and mini apps you open are contacted as in the official app.

## Русский

С серверами Telegram PureGram общается так же, как официальное приложение; к этому относится
[политика конфиденциальности](https://telegram.org/privacy) Telegram. Свой сервер у PureGram нужен для одного —
анонимного счётчика.

**Анонимный счётчик**, по умолчанию включённый, показывает создателям PureGram, сколько людей пользуется приложением.
Пока приложение открыто, оно раз в две минуты и ещё раз при выходе отправляет случайный номер этой установки, номер
сборки PureGram, версию iOS, модель телефона и язык приложения. Аккаунт, номер телефона, имя, чаты и контакты не
отправляются никогда. Сервер хранит хеш случайного номера и даты первого и последнего посещения, IP-адреса не
записывает, а установки, которых не было 400 дней, удаляет. Пока включён MTProto-прокси, ничего не отправляется.
Выключить счётчик: **Настройки → PureGram → Ещё → Настройки PureGram → Анонимный счётчик**; случайный номер при этом
стирается. Код сервера лежит в [server/stats](server/stats).

Сохранённые сообщения, история правок, прежние имена и фото людей, ваши заметки о них, фильтры и настройки остаются на
вашем устройстве. Прочитать их может каждый, кто откроет приложение или резервную копию устройства.

Замер плавности, по умолчанию выключенный, записывает опоздавшие кадры: их время и длину, названия экранов и функций
программы, модель телефона и версию iOS. Имён, чатов и сообщений в нём нет. Отчёт покидает устройство, только когда вы
сами им поделитесь.

К другим сервисам приложение обращается только ради этих функций:

| Функция | Куда | Что отправляется |
| --- | --- | --- |
| Переводчик Google, если вы его выбрали | translate.googleapis.com | переводимый текст |
| Расшифровка голосовых и субтитры без Premium | Apple | звук, если для языка нет модели на устройстве |
| Маски для камеры | ghostpixel.win (сторонний каталог) | запрос каталога и масок, которые вы скачиваете |
| Анонимный счётчик, по умолчанию включён | сервер PureGram | случайный номер, сборка, версия iOS, модель, язык |
| Значки PureGram у имён, по умолчанию включены | raw.githubusercontent.com (этот репозиторий) | запрос списка значков, не чаще двух раз в день |
| Загрузка из TikTok, по умолчанию выключена | tiktok.com | ссылка |
| Встроенные прокси (VLESS, VMess, Trojan, Shadowsocks), по умолчанию выключены | сервер и адрес подписки, которые вы укажете | запрос подписки, затем трафик Telegram |

Каждый такой сервис видит и ваш IP-адрес. Ссылки, боты и мини-приложения открываются так же, как в официальном
приложении.
