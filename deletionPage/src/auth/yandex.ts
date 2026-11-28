import { config } from '../config'
import { AuthSession } from '../types'
import { cleanUrl, currentPageUrl, randomString } from '../utils'

export interface RedirectResult {
  /** true if the url contains the result of a Yandex authorization redirect */
  handled: boolean
  session?: AuthSession
  error?: string
}

const STATE_STORAGE_KEY = 'wt-yandex-state'

/**
 * Starts the Yandex OAuth implicit flow:
 * redirects the user to oauth.yandex.ru, which redirects back to this page with
 * the access token in the url fragment (#access_token=...&state=...).
 * The token is validated by the backend via https://login.yandex.ru/info.
 */
export function startYandexLogin(): void {
  const state = randomString(32)
  sessionStorage.setItem(STATE_STORAGE_KEY, state)

  const url = new URL(config.yandex.authorizeUrl)
  url.searchParams.set('response_type', 'token')
  url.searchParams.set('client_id', config.yandex.clientId)
  url.searchParams.set('redirect_uri', currentPageUrl())
  url.searchParams.set('state', state)
  window.location.assign(url.toString())
}

/** Checks the url for the Yandex redirect result, must be called on page load */
export function completeYandexLogin(): RedirectResult {
  if (!window.location.hash) {
    return { handled: false }
  }

  const params = new URLSearchParams(window.location.hash.substring(1))
  const accessToken = params.get('access_token')
  const error = params.get('error')
  if (!accessToken && !error) {
    return { handled: false }
  }

  const state = params.get('state')
  const storedState = sessionStorage.getItem(STATE_STORAGE_KEY)
  sessionStorage.removeItem(STATE_STORAGE_KEY)

  cleanUrl(true, [])

  if (accessToken) {
    if (storedState && state && storedState !== state) {
      return { handled: true, error: 'The authorization state does not match, please try again' }
    }
    return { handled: true, session: { network: 'yandexid', token: accessToken, label: 'Yandex account' } }
  }

  return {
    handled: true,
    error:
      error === 'access_denied'
        ? 'Yandex authorization was cancelled'
        : 'Yandex authorization failed: ' + error,
  }
}
