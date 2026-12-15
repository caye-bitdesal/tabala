# Platform server auth — flows and diagrams

How clients authenticate against `:server`: Google OpenID Connect ID token exchange, invite-only account linking, HS256 access JWT (15 min), rotating refresh token (30 d), and guards on protected routes.

**Normative detail:** `docs/especificacion-tecnica.md` §4.1–4.5, §6.6, §6.10 · **Implementation:** `server/src/main/kotlin/com/bitdesal/tabala/auth/` and `routes/AuthRoutes.kt`, `MeRoutes.kt`.

The same diagrams are embedded in [`spec.html`](spec.html) (requires network once for the Mermaid renderer).

---

## 1. Google sign-in and session creation

Applies to **web** (`client: web`, `mux_refresh` cookie) and **native** (`client: native`, `refreshToken` in JSON). The server steps are identical after the client obtains a Google ID token.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client<br/>(web / native)
    participant G as Google Identity<br/>(GIS / Credential Manager)
    participant A as :server<br/>POST /auth/google
    participant J as Google JWKS<br/>(GOOGLE_JWKS_URL)
    participant L as AccountLinkingService
    participant S as SessionService
    participant T as JwtService
    participant D as SQLite

  Note over C,G: Client generates nonce (web) and obtains ID token
    C->>G: Sign in (openid email profile)
    G-->>C: ID token (JWT, RS256)

  C->>A: POST /api/v1/auth/google<br/>idToken, client, optional nonce<br/>optional Origin (CSRF)
    A->>A: Origin ∈ CORS_ORIGINS if present
    A->>A: Rate limit 20 / 15 min per IP
    A->>J: Fetch / verify RS256 signature
    J-->>A: Public keys (cached)
    A->>A: Check iss, aud, exp/iat, email_verified, nonce

    A->>L: linkOrResolve(sub, email)
    L->>D: Tx: by google_sub → else invited login_email
    alt not_invited or account_disabled
        L-->>A: 403
        A-->>C: Error JSON
    else active / first invited login
        L->>D: link google_sub, activate, last_login_at
        L-->>A: userId, role
    end

    A->>S: createSession(userId, clientType, userAgent)
    S->>D: Insert session + refresh hash (32 B random)
    S-->>A: sid, refresh token (opaque)

    A->>T: issue HS256 JWT (sub, role, sid, 15 min)
    T-->>A: accessToken

    alt client web
        A-->>C: 200 AuthTokenResponse<br/>Set-Cookie mux_refresh (HttpOnly)
    else client native
        A-->>C: 200 + accessToken + refreshToken body
    end
```

---

## 2. Account linking (invite-only)

Decision tree after the Google ID token passes cryptographic and claim checks.

```mermaid
flowchart TD
    Start([Verified Google identity<br/>sub + email]) --> BySub{Row in<br/>google_identities<br/>for sub?}

    BySub -->|yes| Disabled1{account<br/>disabled?}
    Disabled1 -->|yes| E403a[403 account_disabled]
    Disabled1 -->|no| Invited1{status<br/>invited?}
    Invited1 -->|yes| Act1[activate + last_login_at]
    Invited1 -->|no| Touch1[last_login_at only]
    Act1 --> OK([200: issue session + JWT])
    Touch1 --> OK

    BySub -->|no| ByEmail{user_accounts<br/>login_email = email<br/>lowercase?}
    ByEmail -->|no| E403b[403 not_invited]
    ByEmail -->|yes| Disabled2{status<br/>disabled?}
    Disabled2 -->|yes| E403a
    Disabled2 -->|no| Already{google_sub<br/>already set?}
    Already -->|yes| E403b
    Already -->|no| Invited2{status<br/>invited?}
    Invited2 -->|no| E403b
    Invited2 -->|yes| Link[insert google_identities<br/>activate + last_login_at]
    Link --> OK

    note1[Google email change after link:<br/>login_email is NOT updated]
    Touch1 -.-> note1
```

---

## 3. Refresh session (rotating token)

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant A as :server<br/>POST /auth/refresh
    participant S as SessionService
    participant T as JwtService
    participant D as SQLite

    C->>A: POST /api/v1/auth/refresh<br/>mux_refresh cookie (web) or<br/>body refreshToken (native)
    A->>A: Origin check + rate 60/min per IP

    A->>S: rotate(refresh token)
    S->>D: Lookup hash; check session + account active

    alt token unknown or expired
        S-->>A: 401
        A-->>C: unauthenticated
    else token already used reuse attack
        S->>D: Revoke entire session
        S-->>A: 401 session_revoked
        A-->>C: clear cookie if web
    else valid first use
        S->>D: Invalidate old hash; store new hash;<br/>slide 30 d expiry; touch last_used_at
        S-->>A: sid, new refresh, userId, role
        A->>T: issue new access JWT
        A-->>C: 200 + accessToken (+ Set-Cookie web)
    end
```

---

## 4. Protected API request

Every authenticated `/api/v1/*` route (except auth refresh without Bearer) follows this pipeline after Ktor JWT validation.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant K as Ktor Authentication<br/>(JWT Bearer)
    participant T as JwtService
    participant S as SessionService
    participant P as ConsentRequiredPlugin
    participant H as Route handler

    C->>K: Request + Authorization: Bearer access JWT
    K->>T: verify signature, iss, exp (30s leeway)<br/>optional JWT_SECRET_PREVIOUS
    T-->>K: userId, role, sid

    K->>S: assertActive(sid, userId)
    Note over S: In-memory cache ≤ 30s;<br/>immediate invalidation on logout/revoke
    S-->>K: OK or 401

    K->>K: RequestUserIdKey = userId

    K->>P: Before handler
    alt consent.dataProcessing = false<br/>and route not allowlisted
        P-->>C: 403 consent_required
    else allowed or consent granted
        P->>H: continue
        H-->>C: 2xx / business errors
    end
```

### Server-side pipeline (flowchart)

```mermaid
flowchart LR
    subgraph login [POST /auth/google]
        O1[Origin CSRF] --> R1[Rate limit]
        R1 --> V[GoogleIdTokenService]
        V --> L[AccountLinkingService]
        L --> CR[SessionService.create]
        CR --> I[JwtService.issue]
    end

    subgraph protected [Bearer request]
        J[JwtService.verify] --> SA[SessionService.assertActive]
        SA --> UID[RequestUserIdKey]
        UID --> CN[ConsentRequiredPlugin]
        CN --> RH[Handler]
    end
```

---

## 5. Logout and consent allowlist

### Logout current session (`POST /auth/logout`)

Works with a **valid Bearer** (revokes that `sid`) or, if the access JWT expired, with **`mux_refresh`** / body `refreshToken` only. Always clears the cookie and returns `204`.

```mermaid
flowchart TD
    L0[POST /auth/logout] --> O[Origin check if present]
    O --> B{Valid Bearer<br/>JWT?}
    B -->|yes| R1[Revoke sid from JWT]
    B -->|no| C{Valid refresh<br/>cookie or body?}
    C -->|yes| R2[Revoke that session]
    C -->|no| Nop[No session to revoke]
    R1 --> CLR[Set-Cookie mux_refresh Max-Age=0]
    R2 --> CLR
    Nop --> CLR
    CLR --> R204[204 No Content]
```

### Routes allowed while `consent.dataProcessing = false`

```mermaid
flowchart TD
    A[Authenticated request] --> C{consent.dataProcessing?}
    C -->|true| OK[Proceed to handler]
    C -->|false| W{Path on allowlist?}
    W -->|yes| OK
    W -->|no| CR[403 consent_required]

    subgraph allow [Allowlist]
        M1[GET/PATCH /me]
        M2[GET /me/export]
        M3[GET/DELETE /me/sessions…]
        M4[POST /auth/logout, logout-all]
    end
```

---

## 6. How to verify locally

1. Configure env per `platform-server-infra` (`GOOGLE_CLIENT_IDS`, `JWT_SECRET`, `GOOGLE_JWKS_URL`, `CORS_ORIGINS`, …).
2. Run `./gradlew :server:test` — includes JWKS test server and §10.1.3-style integration tests.
3. For manual HTTP checks, use the scenarios in `AuthIntegrationTest` and `AuthRoutesTest` (never log raw ID tokens or refresh tokens).