import { config } from '../config'

interface TelegramLoginResult {
  id_token?: string
  error?: string
}

interface TelegramLoginOptions {
  client_id: string | number
  scope?: string[]
  nonce?: string
  lang?: string
}

declare global {
  interface Window {
    Telegram?: {
      Login: {
        auth: (options: TelegramLoginOptions, callback: (result: TelegramLoginResult) => void) => void
      }
    }
  }
}

let scriptPromise: Promise<void> | null = null

/**
 * Loads the official Telegram Login library, which opens a popup on oauth.telegram.org
 * and delivers an OIDC id token (JWT) back to the page.
 * The token is validated by the backend against the bot client id.
 */
function loadTelegramLogin(): Promise<void> {
  if (window.Telegram?.Login) {
    return Promise.resolve()
  }
  if (scriptPromise) {
    return scriptPromise
  }

  scriptPromise = new Promise<void>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = config.telegram.scriptUrl
    script.async = true
    script.addEventListener('load', () => resolve())
    script.addEventListener('error', () => {
      scriptPromise = null
      script.remove()
      reject(new Error('Failed to load the Telegram script'))
    })
    document.head.appendChild(script)
  })
  return scriptPromise
}

/** Opens the Telegram Login popup and resolves with the Telegram id token (JWT) */
export async function loginWithTelegram(): Promise<string> {
  await loadTelegramLogin()

  const telegram = window.Telegram
  if (!telegram) {
    throw new Error('Failed to load the Telegram script')
  }

  return new Promise<string>((resolve, reject) => {
    telegram.Login.auth(
      { client_id: config.telegram.clientId, scope: ['profile'] },
      (result) => {
        if (result?.id_token) {
          resolve(result.id_token)
        } else {
          reject(
            new Error(
              result?.error === 'popup_closed'
                ? 'The Telegram login popup was closed'
                : 'Telegram login failed: ' + (result?.error ?? 'no id token'),
            ),
          )
        }
      },
    )
  })
}
