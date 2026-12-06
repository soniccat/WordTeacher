# Frontend: Account Deletion Page

The web frontend lives in [deletionPage](../deletionPage). It is a single web page that lets users request deletion of their Word Teacher account — a page Google Play requires every app with account creation to provide on the web, so users can delete their account even without the app installed.

## What it does

1. **Verify identity** — the user signs in with the same social network they use in the app: Google, Yandex ID, VK ID or Telegram.
2. **Confirm** — the user checks "I understand…" and presses "Delete my account".
3. **Delete request** — the page calls the backend's `POST /api/auth/social/{networkType}/delete` endpoint (implemented in the auth microservice, see [api.md](api.md)) and shows the result. If the user can't sign in, the page offers an email fallback for manual processing.

## Tech stack

React 18 + TypeScript, built with Vite. No UI libraries — a single hand-written page with its own styles. OAuth sign-in modules per network: Google Identity Services button, Yandex OAuth 2.0 implicit flow, VK ID (OAuth 2.1 with PKCE), Telegram Login widget.

## More details

* [deletionPage/README.md](../deletionPage/README.md) — the delete API contract, per-network sign-in flows, configuration, build and deployment instructions (the page is hosted behind nginx and served as static files).
* [deletionPage/LOCAL_RUN.md](../deletionPage/LOCAL_RUN.md) — how to run the page locally (dev server, environment variables, production build preview).
