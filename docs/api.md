# Tabala API Guide

Quick-start reference for external API consumers (Astro public site, scripts, future mobile/desktop clients) and operators deploying the Tabala backend for Muixeranga d'Elx.

## Base URLs & Contract

| Surface | Production | Local development |
|---|---|---|
| API base (v1) | `https://api.muixerangadelx.com/api/v1` | `http://localhost:8080/api/v1` |
| Health check | `https://api.muixerangadelx.com/api/health` | `http://localhost:8080/api/health` |
| OpenAPI 3.1 YAML | `https://api.muixerangadelx.com/api/v1/openapi.yaml` | `http://localhost:8080/api/v1/openapi.yaml` |
| Swagger UI (read-only) | `https://api.muixerangadelx.com/api/v1/docs` | `http://localhost:8080/api/v1/docs` |

- `GET /api/v1/openapi.yaml` is always public (`Content-Type: application/yaml; charset=utf-8`) and stays strictly in sync with the Ktor routing tree via `OpenApiRouteSyncTest`.
- `GET /api/v1/docs` serves vendored, self-hosted Swagger UI (no external CDN) in read-only mode (`supportedSubmitMethods: []`) when `ENABLE_API_DOCS=true` (the default). Set `ENABLE_API_DOCS=false` in `/etc/muixeranga/env` to disable `/api/v1/docs` (`404`).
- All JSON payloads use UTF-8 (`application/json`). Clients should ignore unknown JSON fields so additive changes never break compatibility.

---

## Obtaining a Google ID Token for Testing (OAuth 2.0 Playground)

Tabala does not store passwords. Every authenticated session starts by exchanging a Google OpenID Connect **ID token** whose `aud` claim matches one of the server's `GOOGLE_CLIENT_IDS` and whose verified email belongs to an invited or active account.

1. Read the public Google OAuth client ID from the backend:
   ```bash
   API_BASE="https://api.muixerangadelx.com"
   curl -fsS "$API_BASE/api/v1/auth/config"
   # {"googleClientId":"<CLIENT_ID>.apps.googleusercontent.com"}
   ```
2. Open [Google OAuth 2.0 Playground](https://developers.google.com/oauthplayground/).
3. Click the **Settings** (gear) icon in the top-right corner:
   - Check **Use your own OAuth credentials**.
   - Enter Tabala's **OAuth Client ID** (from step 1) and its matching **OAuth Client secret** (from Google Cloud Console; ensure `https://developers.google.com/oauthplayground` is listed as an authorized redirect URI for test credentials).
   - Keep **OAuth flow** set to **Server-side** and close the settings panel.
4. In **Step 1 (Select & authorize APIs)**, enter the OpenID Connect scopes in the input box:
   ```text
   openid email profile
   ```
   Click **Authorize APIs** and sign in with an invited Google account.
5. In **Step 2 (Exchange authorization code for tokens)**, click **Exchange authorization code for tokens**.
6. Copy the `id_token` value from the JSON response (not `access_token`).

> **Note:** Google ID tokens expire after ~1 hour and are only sent once to `POST /api/v1/auth/google`. Afterward, use Tabala's own JWT access token and rotating refresh token.

---

## End-to-End `curl` Workflow (`client: "native"`)

External scripts and native clients pass `"client": "native"` so the rotating 30-day refresh token is returned in the JSON body instead of an `HttpOnly` browser cookie.

### 1. Check health

```bash
API_BASE="https://api.muixerangadelx.com"

curl -fsS "$API_BASE/api/health"
# {"status":"ok","version":"1.0.0","db":"ok"}
```

### 2. Exchange the Google ID token for a Tabala session

```bash
GOOGLE_ID_TOKEN="<paste-id-token-from-oauth-playground>"

AUTH_JSON="$(curl -fsS -X POST "$API_BASE/api/v1/auth/google" \
  -H "Content-Type: application/json" \
  -d "{
    \"idToken\": \"$GOOGLE_ID_TOKEN\",
    \"client\": \"native\",
    \"deviceName\": \"curl-cli\"
  }")"

ACCESS_TOKEN="$(printf '%s' "$AUTH_JSON" | jq -r '.accessToken')"
REFRESH_TOKEN="$(printf '%s' "$AUTH_JSON" | jq -r '.refreshToken')"
```

- `accessToken` is a signed HS256 JWT valid for **15 minutes** (`expiresIn: 900`).
- `refreshToken` is an opaque single-use token valid for **30 days** (sliding expiration on rotation).

### 3. Inspect current profile and permissions (`GET /api/v1/me`)

```bash
ME_JSON="$(curl -fsS "$API_BASE/api/v1/me" \
  -H "Authorization: Bearer $ACCESS_TOKEN")"

printf '%s\n' "$ME_JSON" | jq '{id: .user.id, role: .user.account.role, version: .user.version, permissions: .permissions}'
```

### 4. Accept initial RGPD consent or update self-profile (`PATCH /api/v1/me`)

Until `consent.dataProcessing` is `true`, non-allowlisted endpoints return `403 consent_required`. Every `PATCH` uses JSON Merge Patch (RFC 7386) and requires the current optimistic-concurrency `version`:

```bash
CURRENT_VERSION="$(printf '%s' "$ME_JSON" | jq -r '.user.version')"

curl -fsS -X PATCH "$API_BASE/api/v1/me" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{
    \"version\": $CURRENT_VERSION,
    \"preferredLocale\": \"ca\",
    \"consent\": {
      \"dataProcessing\": true
    }
  }" | jq '{version, preferredLocale, consent}'
```

If another write occurred in the meantime, the server responds `409 version_conflict` with the latest object in `error.current`.

### 5. Call authenticated endpoints

Pass `Authorization: Bearer $ACCESS_TOKEN` on every protected request:

```bash
# List active sessions
curl -fsS "$API_BASE/api/v1/me/sessions" \
  -H "Authorization: Bearer $ACCESS_TOKEN" | jq

# Upload own avatar (JPEG, PNG, or WebP; max 5 MB)
curl -fsS -X PUT "$API_BASE/api/v1/me/avatar" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -F "file=@./avatar.jpg" | jq

# Delete own avatar
curl -fsS -i -X DELETE "$API_BASE/api/v1/me/avatar" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

Domain resource endpoints (such as listing or creating events with role `technical`: `GET /api/v1/events`, `POST /api/v1/events`) use the exact same `Authorization: Bearer $ACCESS_TOKEN` header and appear in `/api/v1/openapi.yaml` as each feature slice is merged.

### 6. Rotate the refresh token (`POST /api/v1/auth/refresh`)

When the 15-minute JWT expires, send the current `refreshToken` to receive a new JWT and a new `refreshToken`:

```bash
REFRESH_JSON="$(curl -fsS -X POST "$API_BASE/api/v1/auth/refresh" \
  -H "Content-Type: application/json" \
  -d "{ \"refreshToken\": \"$REFRESH_TOKEN\" }")"

ACCESS_TOKEN="$(printf '%s' "$REFRESH_JSON" | jq -r '.accessToken')"
REFRESH_TOKEN="$(printf '%s' "$REFRESH_JSON" | jq -r '.refreshToken')"
```

> **Security:** Refresh tokens are single-use. Reusing a previously rotated token immediately revokes the entire session and returns `401 session_revoked`.

### 7. Log out

Revoke the current session (or every session for the user):

```bash
# Revoke current session (idempotent)
curl -fsS -i -X POST "$API_BASE/api/v1/auth/logout" \
  -H "Authorization: Bearer $ACCESS_TOKEN"

# Revoke all active sessions for this user
curl -fsS -i -X POST "$API_BASE/api/v1/auth/logout-all" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

---

## Error Envelope

All non-2xx responses use a unified JSON envelope (`ApiErrorResponse`):

```json
{
  "error": {
    "code": "validation_failed",
    "message": "Hi ha camps amb errors.",
    "fields": {
      "version": "required"
    }
  }
}
```

- `error.code` is a stable English machine-readable code (`bad_request`, `invalid_json`, `unauthenticated`, `invalid_google_token`, `session_revoked`, `forbidden`, `not_invited`, `account_disabled`, `field_not_editable`, `consent_required`, `not_found`, `version_conflict`, `file_too_large`, `unsupported_media_type`, `validation_failed`, `rate_limited`, `internal_error`).
- `error.message` is a human-readable message for end users.
- `error.fields` is optionally present on `403 field_not_editable` and `422 validation_failed`.
- `error.current` is optionally present on `409 version_conflict`.

---

## Manual Deployment & Rollback (VPS)

Automated deployments run on push to `main` via `.github/workflows/deploy-server.yml` and `.github/workflows/deploy-web.yml` only after tests pass. Both workflows invoke the local scripts under `scripts/`.

### Deploy artifacts manually

```bash
# Backend fat JAR -> /opt/muixeranga/releases/app-YYYYMMDD-HHMM.jar
./gradlew :server:buildFatJar
DEPLOY_HOST="<vps-host>" ./scripts/deploy-server.sh

# Webapp wasmJs bundle -> /var/www/admin/
./gradlew :app:webApp:wasmJsBrowserDistribution -PapiBaseUrl=https://api.muixerangadelx.com/api/v1
DEPLOY_HOST="<vps-host>" ./scripts/deploy-web.sh
```

`scripts/deploy-server.sh` polls `https://api.muixerangadelx.com/api/health` for up to 60 seconds (`30 × 2s`) and only prunes older JARs after health succeeds, keeping the **5 most recent releases** while never deleting the active symlink target.

### Manual rollback (backend)

1. Connect as `deploy` and list available releases (the active symlink is `/opt/muixeranga/app.jar`):
   ```bash
   ssh deploy@"$DEPLOY_HOST" "readlink -f /opt/muixeranga/app.jar && ls -lt /opt/muixeranga/releases/app-*.jar"
   ```
2. Point the active symlink to the previous release JAR and restart the `muixeranga` service in one command:
   ```bash
   ssh deploy@"$DEPLOY_HOST" "ln -sfn /opt/muixeranga/releases/<prev>.jar /opt/muixeranga/app.jar && sudo systemctl restart muixeranga"
   ```
3. Verify the rolled-back service is healthy:
   ```bash
   curl -fsS https://api.muixerangadelx.com/api/health
   ```
