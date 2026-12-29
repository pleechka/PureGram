#!/bin/bash
# setup.sh: run as root from this folder. Installs or updates the counter, prints the certificate's SHA-256.
set -euo pipefail
cd "$(dirname "$0")"
folder=/var/lib/puregram-stats
id puregram-stats > /dev/null 2>&1 || useradd --system --no-create-home --home-dir "$folder" --shell /usr/sbin/nologin puregram-stats
install -d -m 755 /opt/puregram-stats
install -m 644 puregram_stats.py /opt/puregram-stats/puregram_stats.py
install -d -m 700 -o puregram-stats -g puregram-stats "$folder"
if [ ! -f "$folder/key.pem" ]; then
  openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 7300 -subj "/CN=puregram-stats" -keyout "$folder/key.pem" -out "$folder/cert.pem" 2> /dev/null
  chown puregram-stats:puregram-stats "$folder/key.pem" "$folder/cert.pem"
  chmod 600 "$folder/key.pem"
fi
cat > /usr/local/bin/puregram-stats <<'SH'
#!/bin/bash
exec runuser -u puregram-stats -- env PYTHONDONTWRITEBYTECODE=1 PYTHONIOENCODING=utf-8 PUREGRAM_STATS_DIR=/var/lib/puregram-stats /usr/bin/python3 /opt/puregram-stats/puregram_stats.py "$@"
SH
chmod 755 /usr/local/bin/puregram-stats
install -m 644 puregram-stats.service /etc/systemd/system/puregram-stats.service
systemctl daemon-reload
systemctl enable -q puregram-stats
systemctl restart puregram-stats
openssl x509 -in "$folder/cert.pem" -outform der | sha256sum | cut -d' ' -f1
