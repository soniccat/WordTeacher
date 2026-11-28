const URL_SAFE_CHARSET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_'

/**
 * Random url safe string (the charset and the length match the oauth requirements:
 * [a-zA-Z0-9_-], the length is checked by the caller)
 */
export function randomString(length: number): string {
  const bytes = new Uint8Array(length)
  crypto.getRandomValues(bytes)
  // 256 % 64 == 0, so there is no bias for the 64 character alphabet
  let result = ''
  for (let i = 0; i < length; i++) {
    result += URL_SAFE_CHARSET[bytes[i] & 63]
  }
  return result
}

/** SHA-256 based code challenge for PKCE, encoded as base64url without padding */
export async function createCodeChallenge(codeVerifier: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(codeVerifier))
  return base64Url(new Uint8Array(digest))
}

function base64Url(bytes: Uint8Array): string {
  let binary = ''
  for (const byte of bytes) {
    binary += String.fromCharCode(byte)
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

/** The current page url: it's used as the redirect_uri of all the oauth flows */
export function currentPageUrl(): string {
  return window.location.origin + window.location.pathname
}

/** Decodes the payload of a JWT without validating the signature (for display purposes only) */
export function decodeJwtPayload(token: string): Record<string, unknown> | null {
  try {
    const encodedPayload = token.split('.')[1]
    if (!encodedPayload) {
      return null
    }
    const normalized = encodedPayload.replace(/-/g, '+').replace(/_/g, '/')
    const binary = atob(normalized)
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0))
    return JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>
  } catch {
    return null
  }
}

/** Removes the oauth redirect parameters from the address bar */
export function cleanUrl(removeHash: boolean, queryParamNames: string[]): void {
  const url = new URL(window.location.href)
  for (const name of queryParamNames) {
    url.searchParams.delete(name)
  }
  const search = url.search === '?' ? '' : url.search
  const hash = removeHash ? '' : url.hash
  window.history.replaceState(null, '', url.pathname + search + hash)
}
