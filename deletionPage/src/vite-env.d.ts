/// <reference types="vite/client" />

declare const __APP_VERSION__: string

interface ImportMetaEnv {
  /** Base url of the backend, for example https://aglushkov.ru:9090 */
  readonly VITE_API_BASE_URL?: string
  /** Google OAuth client id, the tokens are validated against it by the backend */
  readonly VITE_GOOGLE_CLIENT_ID?: string
  /** Yandex OAuth client id */
  readonly VITE_YANDEX_CLIENT_ID?: string
  /** VK ID client (app) id */
  readonly VITE_VK_CLIENT_ID?: string
  /** VK ID authorize endpoint */
  readonly VITE_VK_AUTHORIZE_URL?: string
  /** VK ID token endpoint */
  readonly VITE_VK_TOKEN_URL?: string
  /** Telegram Login bot client id */
  readonly VITE_TELEGRAM_CLIENT_ID?: string
  /** Telegram Login script url */
  readonly VITE_TELEGRAM_SCRIPT_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
