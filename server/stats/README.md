# The counter of PureGram's users

A small service for one Linux machine: Python 3 from the system, no other packages, about 12 MB of memory. The app
says «I am here» every two minutes while it is open, the creators see the numbers in **Settings → PureGram → More →
PureGram settings → Admin menu**.

Kept about a device: a hash of its random installation number, when it was first and last seen, the build, the version
of the system, the model and the language. IP addresses are used for limits on requests and are not written down.
Devices that were not seen for 400 days are deleted.

## Badges

The same service keeps the list of PureGram's users, for the badge by their names. A user is in the list while at least
one session of theirs belongs to PureGram: each account in each PureGram is one session, it is confirmed once a day,
removed on logout and forgotten after 90 days of silence. It is not linked to the counter's devices.

Kept about a session: a hash of its random number, a code of the user (the first 8 bytes of
`SHA-256("puregram-user:<Telegram ID>")`) and the time of the last request. Telegram IDs are short, so the code can be
turned back into one by trying them all: treat the list as public. The app downloads the list whole, so the server does
not learn whose names are looked at.

| Request | Body | Answer |
| --- | --- | --- |
| `POST /v1/badge` | `{"user": "<16 hex>", "session": "<32 hex>", "state": "here" or "left"}` | 200; 409: the session belongs to another user, make a new number; 429: later |
| `GET /v1/badges` | `If-None-Match` | `{"version": 1, "users": "<base64, 8 bytes for each user>"}` with an `ETag`, or 304 |

The server can not check that a request about a user comes from that user; it limits an address to 100 new sessions a
day.

## Setting up

Copy this folder to the server and run as root:

```
bash setup.sh
```

It creates the user and the service `puregram-stats` (port 28553), the database and the certificate in
`/var/lib/puregram-stats`, and prints the SHA-256 of the certificate. Running it again updates the program and keeps
the data.

The app takes the address from the build. Put it into the repository secret `PUREGRAM_USAGE_SERVER`, in hex:

```
printf '%s' 'https://ADDRESS:28553|SHA-256|TELEGRAM-ID,TELEGRAM-ID' | xxd -p -c 0
```

The ids are the accounts that see the admin menu. Without the secret the app counts nothing.

## Commands on the server

| Command | What it does |
| --- | --- |
| `puregram-stats code [name]` | a code for the admin menu, works once within 15 minutes |
| `puregram-stats admins` | devices that have access |
| `puregram-stats revoke <name>` | takes the access away |
| `puregram-stats show` | the numbers as text |

Tests: `python3 tests/test_stats.py`.
