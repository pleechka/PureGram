# Privacy / Конфиденциальность

## English

PureGram has no server of its own and no analytics of its own. It talks to Telegram's servers as the official app does;
Telegram's [privacy policy](https://telegram.org/privacy) applies to that.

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
| PureGram badges beside names, on by default | raw.githubusercontent.com (this repository) | a request for the badge list, at most twice a day |
| TikTok downloads, off by default | tiktok.com | the link |
| Built-in proxies (VLESS, VMess, Trojan, Shadowsocks), off by default | the server and subscription address you enter | the subscription request, then Telegram's traffic |

Every such service also sees your IP address. Links, bots and mini apps you open are contacted as in the official app.

## Русский

У PureGram нет ни своего сервера, ни своей аналитики. С серверами Telegram он общается так же, как официальное
приложение; к этому относится [политика конфиденциальности](https://telegram.org/privacy) Telegram.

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
| Значки PureGram у имён, по умолчанию включены | raw.githubusercontent.com (этот репозиторий) | запрос списка значков, не чаще двух раз в день |
| Загрузка из TikTok, по умолчанию выключена | tiktok.com | ссылка |
| Встроенные прокси (VLESS, VMess, Trojan, Shadowsocks), по умолчанию выключены | сервер и адрес подписки, которые вы укажете | запрос подписки, затем трафик Telegram |

Каждый такой сервис видит и ваш IP-адрес. Ссылки, боты и мини-приложения открываются так же, как в официальном
приложении.
