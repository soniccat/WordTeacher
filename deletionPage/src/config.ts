export const config = {
  /** Base url of the auth service (proxied by nginx to the service_auth backend) */
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? 'https://aglushkov.ru:9090',

  google: {
    /**
     * Google OAuth client id. The backend validates tokens with this audience for
     * non-android device types (GoogleIdTokenDesktopAudience in backend/google config).
     * The client must allow the origin of this page as an Authorized JavaScript origin.
     */
    clientId:
      import.meta.env.VITE_GOOGLE_CLIENT_ID ??
      '166526384655-9ji25ddl02vg3d91g8vc2tbvbupl6o3k.apps.googleusercontent.com',
    scriptUrl: 'https://accounts.google.com/gsi/client',
  },

  yandex: {
    /** Yandex OAuth client id (the same as the backend yandexid config) */
    clientId: import.meta.env.VITE_YANDEX_CLIENT_ID ?? '011a534e666149c982e8adaae9327f2b',
    authorizeUrl: 'https://oauth.yandex.ru/authorize',
  },

  vk: {
    /** VK ID client (app) id (VKIDClientID from android_app/vk.properties) */
    clientId: import.meta.env.VITE_VK_CLIENT_ID ?? '51867938',
    authorizeUrl: import.meta.env.VITE_VK_AUTHORIZE_URL ?? 'https://id.vk.ru/authorize',
    tokenUrl: import.meta.env.VITE_VK_TOKEN_URL ?? 'https://id.vk.ru/oauth2/auth',
  },

  telegram: {
    /** Telegram Login bot client id (the same as the backend telegram config) */
    clientId: import.meta.env.VITE_TELEGRAM_CLIENT_ID ?? '8900212242',
    scriptUrl: import.meta.env.VITE_TELEGRAM_SCRIPT_URL ?? 'https://oauth.telegram.org/js/telegram-login.js',
  },

  privacyPolicyUrl: 'https://aglushkov.ru/docs/privacy_policy.html',
  supportEmail: 'soniccat2@gmail.com',

  appVersion: `deletion-web-${__APP_VERSION__}`,
}
