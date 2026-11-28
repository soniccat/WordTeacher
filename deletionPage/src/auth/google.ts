import { config } from '../config'

interface GoogleCredentialResponse {
  credential?: string
}

interface GoogleIdConfig {
  client_id: string
  callback: (response: GoogleCredentialResponse) => void
}

interface GoogleButtonOptions {
  type?: 'standard' | 'icon'
  theme?: 'outline' | 'filled_blue' | 'filled_black'
  size?: 'large' | 'medium' | 'small'
  shape?: 'rectangular' | 'pill' | 'circle' | 'square'
  text?: 'signin_with' | 'continue_with' | 'signup_with' | 'signin' | 'continue'
  logo_alignment?: 'left' | 'center'
  width?: string
}

declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize: (config: GoogleIdConfig) => void
          renderButton: (parent: HTMLElement, options: GoogleButtonOptions) => void
        }
      }
    }
  }
}

let scriptPromise: Promise<void> | null = null

function loadGoogleIdentityServices(): Promise<void> {
  if (window.google?.accounts?.id) {
    return Promise.resolve()
  }
  if (scriptPromise) {
    return scriptPromise
  }

  scriptPromise = new Promise<void>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = config.google.scriptUrl
    script.async = true
    script.defer = true
    script.addEventListener('load', () => resolve())
    script.addEventListener('error', () => {
      scriptPromise = null
      script.remove()
      reject(new Error('Failed to load the Google sign-in script'))
    })
    document.head.appendChild(script)
  })
  return scriptPromise
}

/**
 * Renders the official Google sign-in button into the parent element and calls
 * onIdToken with a Google id token (JWT) when the user signs in.
 * The token is validated by the backend against the configured client id.
 */
export async function renderGoogleSignInButton(
  parent: HTMLElement,
  onIdToken: (idToken: string) => void,
): Promise<void> {
  await loadGoogleIdentityServices()

  const google = window.google
  if (!google) {
    throw new Error('Failed to load the Google sign-in script')
  }

  google.accounts.id.initialize({
    client_id: config.google.clientId,
    callback: (response) => {
      if (response.credential) {
        onIdToken(response.credential)
      }
    },
  })

  parent.replaceChildren()
  google.accounts.id.renderButton(parent, {
    type: 'standard',
    theme: 'outline',
    size: 'large',
    shape: 'pill',
    text: 'continue_with',
    logo_alignment: 'left',
  })
}
