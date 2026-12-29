# The counter of PureGram's users

A small service for one Linux machine: Python 3 from the system, no other packages, about 12 MB of memory. The app
says «I am here» every two minutes while it is open, the creators see the numbers in **Settings → PureGram → More →
PureGram settings → Admin menu**.

Kept about a device: a hash of its random installation number, when it was first and last seen, the build, the version
of the system, the model and the language. IP addresses are used for limits on requests and are not written down.
Devices that were not seen for 400 days are deleted.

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
