# Running the page locally with Vite

## Prerequisites

- **Node.js** (18 or newer) and **npm** — check with:
  ```bash
  node --version
  npm --version
  ```
- Dependencies installed (first time only, creates `node_modules/`):
  ```bash
  cd deletionPage
  npm install
  ```

## Development server

```bash
cd deletionPage
npm run dev
```

Vite starts a dev server and prints the address, usually:

```
  ➜  Local:   http://localhost:5173/
```

Open it in a browser. While the server runs:

- every file edit under `src/` and `index.html` is reloaded in the browser instantly (hot module replacement);
- the server keeps running in that terminal — stop it with `q` or `Ctrl+C`;
- if port 5173 is busy, Vite automatically takes the next free one (watch the printed URL).

Useful flags (when the default doesn't fit):

```bash
npm run dev -- --port 3000      # use a specific port
npm run dev -- --host           # also listen on the LAN IP (test from a phone)
```

## Configuration

Environment variables are read from `.env.local` (git-ignored, see `.env.example` for all
options). Example — point the delete request to a locally running backend:

```bash
cp .env.example .env.local
# edit .env.local:
#   VITE_API_BASE_URL=http://localhost:4000
```

Vite reads env files only at startup — **restart the dev server** after changing them.

## Production build and preview

To check the exact bundle that will be deployed:

```bash
npm run build     # type-checks (tsc) and outputs static files to dist/
npm run preview   # serves dist/ at http://localhost:4173/
```

`dist/` is a fully static site (relative asset paths), so it can also be opened from any
web server — just not via `file://` (the `crypto.subtle` API used for VK PKCE requires a
secure context: `https://` or `localhost`).

## What to expect without OAuth registration

The page itself, all steps, styles and result banners work out of the box. The sign-in
buttons complete only if `http://localhost:5173/` (or `http://<lan-ip>:5173/`) is
registered in the corresponding OAuth app — otherwise the provider rejects the request:

- Google — Authorized JavaScript origins;
- Yandex — Redirect URIs;
- VK — trusted redirect urls;
- Telegram — @BotFather → Bot Settings → Login Widget → Allowed URLs.

If sign-in works but the delete request fails, check that the backend from
`VITE_API_BASE_URL` is running and reachable.
