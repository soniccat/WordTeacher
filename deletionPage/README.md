# Word Teacher — Account Deletion Page

A React + TypeScript (Vite) web page that lets users request deletion of their Word Teacher
account, as required by the
[Google Play app account deletion requirements](https://support.google.com/googleplay/android-developer/answer/13327111).

The user verifies their identity by signing in with the same social network they use in the app
(Google, Yandex, VK ID or Telegram). The obtained token is sent to the backend:

```
POST {VITE_API_BASE_URL}/api/auth/social/{google|vkid|yandexid|telegram}/delete
Headers: X-Device-Id, X-Device-Type: desktop, X-App-Version
Body: {"token": "<social network token>"}
```

The backend route (see `backend/service_auth/internal/routing/authdelete`) validates the token
and returns `200` with `{status: "ok", value: {user: {id, networkType}}}` on success, or an error
code (400 / 401 / 500) with `{status: "error", value: {message}}`. The page shows a success or an
error message depending on the response code. The route also answers CORS preflight requests,
so the page can be hosted on any origin.

Users who can't sign in can send their request to the support email (see "Can't sign in?" section
on the page) — this is an accepted alternative per the Google Play requirements.

## How each network sign-in works

| Network  | Flow | Token sent to the backend |
| -------- | ---- | ------------------------- |
| Google   | [Google Identity Services](https://developers.google.com/identity/gsi/web) button (in page, no redirect) | OIDC `id_token` (JWT), validated by the backend against the desktop audience client id |
| Yandex   | OAuth 2.0 implicit flow: redirect to `oauth.yandex.ru/authorize` → back to the page with `#access_token=...` | OAuth access token, validated by the backend via `login.yandex.ru/info` |
| VK ID    | OAuth 2.1 authorization code flow with PKCE: redirect to `id.vk.ru/authorize` → back with `?code=...` → the code is exchanged at `id.vk.ru/oauth2/auth` | Access token, validated by the backend via `api.vk.com/method/secure.checkToken` |
| Telegram | [Telegram Login](https://core.telegram.org/bots/telegram-login) library (`oauth.telegram.org/js/telegram-login.js`) opens a popup and returns an OIDC `id_token` | `id_token` (JWT), validated by the backend against the bot client id |

## Development

```bash
npm install
npm run dev   # http://localhost:5173
```

Configuration is read from environment variables (see `.env.example`, all values are public
client ids, not secrets). Create `.env.local` to override the defaults.

For local sign-in testing, each network's oauth app must allow `http://localhost:5173/`
(see the registration checklist below).

## Build & deploy

```bash
npm run build   # produces dist/
```

The build uses a relative base path (`base: './'` in `vite.config.ts`), so `dist/` can be hosted
under any path. For example, copy it to the nginx www directory to serve it at
`https://aglushkov.ru/docs/delete/`:

```bash
cp -r dist /Users/Shared/WordTeacher/www/data/docs/delete
```

Note: the page must be served over HTTPS (or localhost) — the `crypto.subtle` API used for PKCE
requires a secure context.

## OAuth app registration checklist

Before the page works in production, the page origin (e.g. `https://aglushkov.ru/docs/delete/`)
must be registered in each network's app settings:

- **Google** — the client used by the page (`VITE_GOOGLE_CLIENT_ID`, by default the value of
  `GoogleIdTokenDesktopAudience` from `backend/google`) must be a *Web application* type OAuth
  client with the page origin added to **Authorized JavaScript origins**
  (Google Cloud Console → APIs & Services → Credentials).
- **Yandex** — add the page url to **Redirect URI** of the app with the
  `VITE_YANDEX_CLIENT_ID` id (oauth.yandex.ru → your app → Platforms → Web services).
  The url must match exactly, including the trailing slash.
- **VK** — add the page url as a **trusted redirect url** of the VK ID app
  (`VITE_VK_CLIENT_ID`, see [dev.vk.com](https://dev.vk.com/) → your app).
- **Telegram** — add the page url to the allowed urls of the bot via **@BotFather**
  (/mybots → the bot → Bot Settings → Login Widget / Web Login → Allowed URLs).
  The bot client id must match `VITE_TELEGRAM_CLIENT_ID`.

The VK endpoints default to `https://id.vk.ru` (the current domain). If the app was configured
for the legacy domain, set `VITE_VK_AUTHORIZE_URL=https://id.vk.com/authorize` and
`VITE_VK_TOKEN_URL=https://id.vk.com/oauth2/auth`.

If the page is hosted with a restrictive `Cross-Origin-Opener-Policy` header, the Telegram popup
may fail to deliver its result — either omit COOP or set it to `same-origin-allow-popups`.

## Backend

The route is implemented in `backend/service_auth/internal/routing/authdelete`
(`POST /api/auth/social/{networkType}/delete`):

- parses and validates the path param, the headers and the body (the same input as
  `/api/auth/social/{networkType}`),
- resolves the user with the same `user_provider` logic used for authorization (the token
  validation per network: Google id token check, Yandex `login.yandex.ru/info`,
  VK `secure.checkToken`, Telegram JWT verification),
- adds CORS headers so the page can call it from the browser,
- and returns `200` with the resolved user id — the account deletion itself is left as a TODO.

Note: `user_provider` now accepts `X-Device-Type: desktop` for the Yandex and VK token validation
(previously only `android` was allowed), because the web page obtains tokens via web OAuth flows
and sends `desktop`.

## Content notes

- The "What will be deleted" list describes the data generically (account, profile, synced card
  sets and learning progress) — adjust it to match the actual deletion implementation.
- If subscriptions are ever added to the app, a "cancel your subscription first" step must be
  shown on this page (Google Play requirement).
