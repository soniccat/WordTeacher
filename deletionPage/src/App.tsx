import { useEffect, useRef, useState } from 'react'
import { config } from './config'
import { describeDeleteResult, requestAccountDeletion } from './api'
import { AuthSession, DeleteResult } from './types'
import { decodeJwtPayload } from './utils'
import { renderGoogleSignInButton } from './auth/google'
import { completeYandexLogin, RedirectResult as YandexRedirectResult, startYandexLogin } from './auth/yandex'
import { completeVkLogin, RedirectResult as VkRedirectResult, startVkLogin } from './auth/vk'
import { loginWithTelegram } from './auth/telegram'

function readString(value: unknown): string | undefined {
  return typeof value === 'string' && value.length > 0 ? value : undefined
}

export default function App() {
  const [session, setSession] = useState<AuthSession | null>(null)
  const [authError, setAuthError] = useState<string | null>(null)
  const [processingRedirect, setProcessingRedirect] = useState(false)
  const [confirmed, setConfirmed] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [result, setResult] = useState<DeleteResult | null>(null)
  const googleButtonRef = useRef<HTMLDivElement | null>(null)

  const applyRedirectResult = (redirectResult: YandexRedirectResult | VkRedirectResult) => {
    if (redirectResult.session) {
      setSession(redirectResult.session)
    } else if (redirectResult.error) {
      setAuthError(redirectResult.error)
    }
  }

  // handle the oauth redirects (Yandex returns the token in the url fragment, VK returns a code to exchange)
  useEffect(() => {
    const yandexResult = completeYandexLogin()
    if (yandexResult.handled) {
      applyRedirectResult(yandexResult)
      return
    }

    const query = new URLSearchParams(window.location.search)
    if (!query.has('code') && !query.has('error')) {
      return
    }

    setProcessingRedirect(true)
    completeVkLogin().then(applyRedirectResult).finally(() => setProcessingRedirect(false))
  }, [])

  // the official Google sign-in button
  useEffect(() => {
    if (session || result) {
      return
    }
    const parent = googleButtonRef.current
    if (!parent) {
      return
    }

    let cancelled = false
    renderGoogleSignInButton(parent, (idToken) => {
      if (cancelled) {
        return
      }
      const payload = decodeJwtPayload(idToken)
      const name = readString(payload?.name)
      const email = readString(payload?.email)
      setSession({
        network: 'google',
        token: idToken,
        label: name && email ? `${name} (${email})` : (name ?? email ?? 'Google account'),
      })
    }).catch(() => setAuthError('Failed to load the Google sign-in script'))

    return () => {
      cancelled = true
    }
  }, [session, result])

  const resetSession = () => {
    setSession(null)
    setAuthError(null)
    setConfirmed(false)
  }

  const resetFlow = () => {
    resetSession()
    setResult(null)
  }

  const handleTelegramLogin = () => {
    setAuthError(null)
    loginWithTelegram()
      .then((idToken) => {
        const payload = decodeJwtPayload(idToken)
        const username = readString(payload?.preferred_username)
        const name = readString(payload?.name)
        setSession({
          network: 'telegram',
          token: idToken,
          label: username
            ? `Telegram: ${username}`
            : name
              ? `Telegram: ${name}`
              : 'Telegram account',
        })
      })
      .catch((error) => setAuthError(error instanceof Error ? error.message : 'Telegram login failed'))
  }

  const handleDelete = async () => {
    if (!session || deleting) {
      return
    }
    setDeleting(true)
    const deleteResult = await requestAccountDeletion(session)
    setResult(deleteResult)
    setDeleting(false)
  }

  const resultDescription = result ? describeDeleteResult(result) : null

  return (
    <div className="page">
      <header className="header">
        <div className="brand">Word Teacher</div>
        <h1>Delete your account</h1>
        <p className="lead">
          This page allows you to request the deletion of your Word Teacher account and the data
          associated with it — even if you no longer have the app installed.
        </p>
      </header>

      <section className="card">
        <h2>What will be deleted</h2>
        <p>When your deletion request is processed, the following data is removed:</p>
        <ul className="deleted-list">
          <li>your Word Teacher account and its sign-in connection (Google, Yandex, VK ID or Telegram);</li>
          <li>your profile data;</li>
          <li>your data stored on our servers, such as the card sets synced from your devices and your learning progress.</li>
        </ul>
        <p className="note">
          Deletion can’t be undone. Once your account is deleted, you won’t be able to restore your
          data — you can always create a new account by signing in again in the app.
        </p>
        <p className="note">
          Some data may be retained for a reasonable period where required by law or for security and
          fraud prevention purposes, as described in our{' '}
          <a href={config.privacyPolicyUrl} target="_blank" rel="noreferrer">
            Privacy Policy
          </a>
          .
        </p>
      </section>

      <section className="card">
        <h2>Request account deletion</h2>

        {!result && (
          <>
            <div className="step">
              <div className="step-title">
                <span className="step-number">1</span>
                <span>Verify your identity</span>
              </div>
              <p className="step-text">
                Sign in with the same service you use to sign in to Word Teacher. We use it only to
                check that the account belongs to you and won’t post anything on your behalf.
              </p>

              {session ? (
                <div className="verified">
                  <span className="verified-check" aria-hidden="true">✓</span>
                  <span>
                    Verified: <strong>{session.label}</strong>
                  </span>
                  <button type="button" className="link-button" onClick={resetSession}>
                    Use another account
                  </button>
                </div>
              ) : processingRedirect ? (
                <p className="muted">Finishing sign-in…</p>
              ) : (
                <div className="auth-buttons">
                  <div className="google-button" ref={googleButtonRef} />
                  <button type="button" className="network-button" onClick={() => { setAuthError(null); startYandexLogin() }}>
                    <YandexIcon />
                    <span>Continue with Yandex</span>
                  </button>
                  <button type="button" className="network-button" onClick={() => { setAuthError(null); void startVkLogin().catch(() => setAuthError('Failed to start the VK sign-in flow')) }}>
                    <VkIcon />
                    <span>Continue with VK ID</span>
                  </button>
                  <button type="button" className="network-button" onClick={handleTelegramLogin}>
                    <TelegramIcon />
                    <span>Continue with Telegram</span>
                  </button>
                </div>
              )}

              {authError && <p className="auth-error">{authError} Please try again or use another sign-in method.</p>}
            </div>

            <div className={session ? 'step' : 'step step-disabled'}>
              <div className="step-title">
                <span className="step-number">2</span>
                <span>Confirm the deletion</span>
              </div>
              <p className="step-text">
                Your account and all the data listed above will be deleted. This can’t be undone.
              </p>
              <label className="confirm-label">
                <input
                  type="checkbox"
                  checked={confirmed}
                  disabled={!session}
                  onChange={(event) => setConfirmed(event.target.checked)}
                />
                <span>I understand that my account and its data will be permanently deleted</span>
              </label>
              <button
                type="button"
                className="button-danger"
                onClick={() => void handleDelete()}
                disabled={!session || !confirmed || deleting}
              >
                {deleting ? 'Sending request…' : 'Delete my account'}
              </button>
            </div>
          </>
        )}

        {result && resultDescription && (
          <div className={result.ok ? 'banner banner-success' : 'banner banner-error'} role="status">
            <div className="banner-title">
              <span aria-hidden="true">{result.ok ? '✓' : '!'}</span>
              <span>{resultDescription.title}</span>
            </div>
            <p>{resultDescription.message}</p>
            <button type="button" className="button" onClick={resetFlow}>
              Start over
            </button>
          </div>
        )}
      </section>

      <section className="card card-muted">
        <h2>Can’t sign in?</h2>
        <p>
          If you can’t verify your identity with any of the services above, email us at{' '}
          <a href={`mailto:${config.supportEmail}`}>{config.supportEmail}</a>. Please tell us which
          service you use to sign in to Word Teacher (Google, Yandex, VK or Telegram) and we’ll
          process your deletion request manually.
        </p>
      </section>

      <footer className="footer">
        <span>Word Teacher</span>
        <a href={config.privacyPolicyUrl} target="_blank" rel="noreferrer">
          Privacy Policy
        </a>
        <a href={`mailto:${config.supportEmail}`}>Contact us</a>
      </footer>
    </div>
  )
}

function YandexIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="12" r="12" fill="#FC3F1D" />
      <text x="12" y="17" textAnchor="middle" fontFamily="Arial, sans-serif" fontSize="13" fontWeight="bold" fill="#fff">
        Я
      </text>
    </svg>
  )
}

function VkIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true">
      <rect width="24" height="24" rx="5" fill="#0077FF" />
      <text x="12" y="15.5" textAnchor="middle" fontFamily="Arial, sans-serif" fontSize="9" fontWeight="bold" fill="#fff">
        VK
      </text>
    </svg>
  )
}

function TelegramIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" fill="#229ED9" aria-hidden="true">
      <path d="M12 0C5.373 0 0 5.373 0 12s5.373 12 12 12 12-5.373 12-12S18.627 0 12 0zm5.562 8.161-1.89 8.916c-.143.633-.52.787-1.05.49l-2.905-2.14-1.402 1.35c-.155.154-.285.285-.585.285l.21-2.966 5.414-4.888c.235-.21-.051-.327-.363-.117l-6.687 4.21-2.883-.898c-.626-.197-.638-.626.13-.926l11.288-4.35c.52-.19.974.117.803.924z" />
    </svg>
  )
}
