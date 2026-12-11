#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SERVER_DIR="$(pwd)"
DATA_DIR="${DESK_PUP_DATA_DIR:-$HOME/.local/share/desk-pup-server}"
PORT="${DESK_PUP_PORT:-42735}"
HOST="${DESK_PUP_HOST:-0.0.0.0}"
AUTH_MODE="${DESK_PUP_AUTH_MODE:-compat}"
SERVICE_NAME="desk-pup-server.service"
UNIT_DIR="$HOME/.config/systemd/user"

./build.sh
mkdir -p "$DATA_DIR" "$UNIT_DIR"

cat > "$UNIT_DIR/$SERVICE_NAME" <<EOF
[Unit]
Description=Desk Pup Lightweight Central Relay Server
After=network-online.target

[Service]
Type=simple
WorkingDirectory=$SERVER_DIR
Environment=DESK_PUP_HOST=$HOST
Environment=DESK_PUP_PORT=$PORT
Environment=DESK_PUP_DATA_DIR=$DATA_DIR
Environment=DESK_PUP_AUTH_MODE=$AUTH_MODE
ExecStart=/usr/bin/java -Xms32m -Xmx128m -cp $SERVER_DIR/build/desk-pup-server.jar:$SERVER_DIR/build/lib/gson.jar:$SERVER_DIR/build/lib/sqlite-jdbc.jar:$SERVER_DIR/build/lib/slf4j-api.jar:$SERVER_DIR/build/lib/slf4j-nop.jar RelayServer
Restart=on-failure
RestartSec=3

[Install]
WantedBy=default.target
EOF

systemctl --user daemon-reload
systemctl --user enable "$SERVICE_NAME"
systemctl --user restart "$SERVICE_NAME"

# Wait briefly for health endpoint
for _ in $(seq 1 20); do
  if curl -fsS "http://127.0.0.1:$PORT/api/v1/health" >/dev/null 2>&1; then
    echo "Service $SERVICE_NAME is UP on http://$HOST:$PORT"
    exit 0
  fi
  sleep 0.25
done

echo "Service failed to pass health check; recent logs:" >&2
journalctl --user -u "$SERVICE_NAME" -n 30 --no-pager >&2
exit 1
