#!/usr/bin/env bash
set -euo pipefail

DEPLOY_USER="${DEPLOY_USER:-deploy}"
ARTIFACT="${ARTIFACT:-server/build/libs/server-all.jar}"
RELEASES_DIR="/opt/muixeranga/releases"
ACTIVE_LINK="/opt/muixeranga/app.jar"
SERVICE_NAME="muixeranga"
HEALTH_URL="${HEALTH_URL:-https://api.muixerangadelx.com/api/health}"
KEEP_RELEASES="${KEEP_RELEASES:-5}"
HEALTH_ATTEMPTS=30
HEALTH_INTERVAL_SECONDS=2

if [[ -z "${DEPLOY_HOST:-}" ]]; then
    echo "Error: DEPLOY_HOST environment variable is required." >&2
    exit 1
fi

if [[ ! -f "$ARTIFACT" ]]; then
    echo "Error: Server fat JAR not found at '$ARTIFACT'. Run './gradlew :server:buildFatJar' first." >&2
    exit 1
fi

if ! [[ "$KEEP_RELEASES" =~ ^[1-9][0-9]*$ ]]; then
    echo "Error: KEEP_RELEASES must be a positive integer (got '$KEEP_RELEASES')." >&2
    exit 1
fi

RELEASE_NAME="app-$(date -u +%Y%m%d-%H%M).jar"
REMOTE_TARGET="${DEPLOY_USER}@${DEPLOY_HOST}"
REMOTE_JAR="${RELEASES_DIR}/${RELEASE_NAME}"

echo "Uploading $ARTIFACT to ${REMOTE_TARGET}:${REMOTE_JAR}..."
scp "$ARTIFACT" "${REMOTE_TARGET}:${REMOTE_JAR}"

echo "Activating ${RELEASE_NAME} and restarting ${SERVICE_NAME}..."
ssh "$REMOTE_TARGET" "ln -sfn '${REMOTE_JAR}' '${ACTIVE_LINK}' && sudo systemctl restart '${SERVICE_NAME}'"

echo "Polling health endpoint (${HEALTH_URL})..."
healthy=false
for attempt in $(seq 1 "$HEALTH_ATTEMPTS"); do
    if response="$(curl -fsS --max-time 5 "$HEALTH_URL" 2>/dev/null)"; then
        echo "Backend healthy on attempt ${attempt}/${HEALTH_ATTEMPTS}: ${response}"
        healthy=true
        break
    fi
    sleep "$HEALTH_INTERVAL_SECONDS"
done

if [[ "$healthy" != true ]]; then
    echo "Error: Backend did not become healthy at ${HEALTH_URL} within $((HEALTH_ATTEMPTS * HEALTH_INTERVAL_SECONDS))s." >&2
    exit 1
fi

echo "Pruning old releases (keeping newest ${KEEP_RELEASES}, preserving active symlink target)..."
ssh "$REMOTE_TARGET" "bash -s -- '${RELEASES_DIR}' '${ACTIVE_LINK}' '${KEEP_RELEASES}'" <<'EOF'
set -euo pipefail
releases_dir="$1"
active_link="$2"
keep_releases="$3"

active_target="$(readlink -f "$active_link" || true)"
count=0

while IFS= read -r jar; do
    [[ -n "$jar" ]] || continue
    count=$((count + 1))
    if (( count <= keep_releases )); then
        continue
    fi
    if [[ -n "$active_target" ]] && [[ "$(readlink -f "$jar")" == "$active_target" ]]; then
        continue
    fi
    rm -f -- "$jar"
done < <(find "$releases_dir" -maxdepth 1 -type f -name 'app-*.jar' -printf '%T@ %p\n' | sort -rn | cut -d' ' -f2-)
EOF

echo "Server deployment succeeded (${RELEASE_NAME})."
