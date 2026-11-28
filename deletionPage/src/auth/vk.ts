import { config } from '../config'
import { AuthSession } from '../types'
import { cleanUrl, createCodeChallenge, currentPageUrl, randomString } from '../utils'

export interface RedirectResult {
  /** true if the url contains the result of a VK ID authorization redirect */
  handled: boolean
  session?: AuthSession
  error?: string
}

const STATE_STORAGE_KEY = 'wt-vk-state'
const VERIFIER_STORAGE_KEY = 'wt-vk-verifier'

interface VkTokenResponse {
  access_token?: string
  user_id?: number
  error?: string
  error_description?: string
}

/**
 * Starts the VK ID OAuth 2.1 authorization code flow with PKCE:
 * redirects the user to id.vk.ru, which redirects back to this page with
 * an authorization code in the url query (?code=...&state=...&device_id=...).
 * The code is then exchanged for an access token, which is validated by the backend
 * via https://api.vk.com/method/secure.checkToken.
 */
export async function startVkLogin(): Promise<void> {
  const state = randomString(32)
  const codeVerifier = randomString(64)
  sessionStorage.setItem(STATE_STORAGE_KEY, state)
  sessionStorage.setItem(VERIFIER_STORAGE_KEY, codeVerifier)

  const codeChallenge = await createCodeChallenge(codeVerifier)

  const url = new URL(config.vk.authorizeUrl)
  url.searchParams.set('response_type', 'code')
  url.searchParams.set('client_id', config.vk.clientId)
  url.searchParams.set('redirect_uri', currentPageUrl())
  url.searchParams.set('state', state)
  url.searchParams.set('code_challenge', codeChallenge)
  url.searchParams.set('code_challenge_method', 'S256')
  window.location.assign(url.toString())
}

/** Checks the url for the VK redirect result and exchanges the code for a token, must be called on page load */
export async function completeVkLogin(): Promise<RedirectResult> {
  const params = new URLSearchParams(window.location.search)
  const code = params.get('code')
  const error = params.get('error')
  if (!code && !error) {
    return { handled: false }
  }

  const errorDescription = params.get('error_description') ?? error
  const state = params.get('state') ?? ''
  const deviceId = params.get('device_id') ?? ''
  const storedState = sessionStorage.getItem(STATE_STORAGE_KEY)
  const storedVerifier = sessionStorage.getItem(VERIFIER_STORAGE_KEY)
  sessionStorage.removeItem(STATE_STORAGE_KEY)
  sessionStorage.removeItem(VERIFIER_STORAGE_KEY)

  cleanUrl(false, ['code', 'state', 'device_id', 'error', 'error_description'])

  if (error) {
    return { handled: true, error: 'VK authorization failed: ' + errorDescription }
  }
  if (!storedState || !storedVerifier || !code) {
    return { handled: true, error: 'The authorization session is broken, please try again' }
  }
  if (state !== storedState) {
    return { handled: true, error: 'The authorization state does not match, please try again' }
  }

  // the token exchange is a CORS simple request: the token is sent in the form body
  // with the x-www-form-urlencoded content type (see the VK ID documentation)
  try {
    const response = await fetch(config.vk.tokenUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'authorization_code',
        code,
        code_verifier: storedVerifier,
        redirect_uri: currentPageUrl(),
        client_id: config.vk.clientId,
        device_id: deviceId,
        state: storedState,
      }).toString(),
    })

    const body = (await response.json()) as VkTokenResponse
    if (!response.ok || !body.access_token) {
      return {
        handled: true,
        error:
          'VK token exchange failed: ' +
          (body.error_description ?? body.error ?? 'response code ' + response.status),
      }
    }

    return {
      handled: true,
      session: {
        network: 'vkid',
        token: body.access_token,
        label: body.user_id !== undefined ? `VK ID ${body.user_id}` : 'VK ID',
      },
    }
  } catch {
    return { handled: true, error: 'Could not exchange the VK authorization code' }
  }
}
