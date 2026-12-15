#!/usr/bin/env bash
set -euo pipefail

DEPLOY_USER="${DEPLOY_USER:-deploy}"
DIST_DIR="${DIST_DIR:-app/webApp/build/dist/wasmJs/productionExecutable}"
REMOTE_DIR="/var/www/admin"
WEB_URL="${WEB_URL:-https://admin.muixerangadelx.com}"

if [[ -z "${DEPLOY_HOST:-}" ]]; then
    echo "Error: DEPLOY_HOST environment variable is required." >&2
    exit 1
fi

if [[ ! -d "$DIST_DIR" ]] || [[ ! -f "${DIST_DIR}/index.html" ]]; then
    echo "Error: Webapp distribution not found at '$DIST_DIR' (missing index.html). Run './gradlew :app:webApp:wasmJsBrowserDistribution' first." >&2
    exit 1
fi

REMOTE_TARGET="${DEPLOY_USER}@${DEPLOY_HOST}"

echo "Syncing ${DIST_DIR}/ to ${REMOTE_TARGET}:${REMOTE_DIR}/..."
rsync -az --delete "${DIST_DIR}/" "${REMOTE_TARGET}:${REMOTE_DIR}/"

echo "Verifying ${WEB_URL}..."
curl -fsSI --max-time 10 "$WEB_URL" >/dev/null

echo "Webapp deployment succeeded (${WEB_URL})."
