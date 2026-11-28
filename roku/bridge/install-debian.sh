#!/usr/bin/env bash
# Install Docker Engine + Compose and start this project's playback bridge.
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
if [[ "$EUID" -ne 0 ]]; then
    exec sudo -- bash "$script_dir/install-debian.sh" "$@"
fi

source /etc/os-release
if [[ "$ID" != debian || "$VERSION_CODENAME" != trixie ]]; then
    echo 'This installer targets Debian 13 (trixie).' >&2
    exit 1
fi

if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then
    apt-get update
    apt-get install -y ca-certificates curl
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
    chmod a+r /etc/apt/keyrings/docker.asc
    cat > /etc/apt/sources.list.d/docker.sources <<EOF
Types: deb
URIs: https://download.docker.com/linux/debian
Suites: trixie
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF
    apt-get update
    apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi

# Start for this setup session, while keeping Docker and its socket off at boot.
systemctl disable docker.service docker.socket containerd.service
systemctl start docker.service
docker compose -f "$script_dir/compose.yml" config --quiet
docker compose -f "$script_dir/compose.yml" up -d --build
docker compose -f "$script_dir/compose.yml" ps

# Verify the API responds, without depending on an external stream being live.
bridge_port="${ROKU_BRIDGE_PORT:-3003}"
for attempt in {1..30}; do
    status="$(curl -s -o /dev/null -w '%{http_code}' --max-time 2 \
        -H 'Content-Type: application/json' -d '{}' \
        "http://127.0.0.1:$bridge_port/api/embed" || true)"
    if [[ "$status" == 400 ]]; then
        echo "Playback bridge is responding on port $bridge_port."
        echo 'Automatic startup is disabled. Start Docker and the bridge manually after reboot.'
        echo 'Use this computer’s LAN IP address in the Roku app; keep the computer awake.'
        exit 0
    fi
    sleep 2
done
docker compose -f "$script_dir/compose.yml" logs --tail 50
echo 'Bridge did not pass its API check. Inspect the logs above.' >&2
exit 1
