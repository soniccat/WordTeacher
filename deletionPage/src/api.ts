import { config } from './config'
import { AuthSession, DeleteResult } from './types'

const DEVICE_ID_STORAGE_KEY = 'wt-deletion-device-id'

/**
 * Sends the social network token to the backend to delete the account:
 * POST {apiBaseUrl}/api/auth/social/{networkType}/delete
 *
 * The headers and the body are the same as for the /api/auth/social/{networkType}
 * method of the backend (see backend/service_auth/internal/routing/authdelete).
 */
export async function requestAccountDeletion(session: AuthSession): Promise<DeleteResult> {
  const url = `${config.apiBaseUrl}/api/auth/social/${session.network}/delete`
  try {
    const response = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Device-Type': 'desktop',
        'X-Device-Id': getDeviceId(),
        'X-App-Version': config.appVersion,
      },
      body: JSON.stringify({ token: session.token }),
    })

    if (response.ok) {
      return { ok: true, statusCode: response.status }
    }

    // extract an error message from the standard backend response: {status: "error", value: {message: "..."}}
    let message: string | undefined
    try {
      const body = (await response.json()) as { status?: string; value?: { message?: string } }
      if (typeof body?.value?.message === 'string' && body.value.message.length > 0) {
        message = body.value.message
      }
    } catch {
      // the body isn't a valid json, ignore it
    }

    return { ok: false, statusCode: response.status, message }
  } catch {
    // a network error, a dns error or the request has been blocked by CORS
    return { ok: false }
  }
}

/** A stable random device id, is sent in the X-Device-Id header */
function getDeviceId(): string {
  let deviceId = localStorage.getItem(DEVICE_ID_STORAGE_KEY)
  if (!deviceId) {
    deviceId = crypto.randomUUID()
    localStorage.setItem(DEVICE_ID_STORAGE_KEY, deviceId)
  }
  return deviceId
}

/** Maps a failed result to a user visible description */
export function describeDeleteResult(result: DeleteResult): { title: string; message: string } {
  if (result.ok) {
    return {
      title: 'Deletion request received',
      message:
        'Your request to delete your Word Teacher account and its associated data has been accepted. ' +
        'If you have any questions, contact us at ' +
        config.supportEmail +
        '.',
    }
  }

  if (result.statusCode === undefined) {
    return {
      title: 'Could not reach the server',
      message:
        'The deletion request could not be sent. Please check your internet connection and try again. ' +
        'If the problem persists, contact us at ' +
        config.supportEmail +
        '.',
    }
  }

  switch (result.statusCode) {
    case 400:
      return {
        title: 'Bad request',
        message: 'The server rejected the request. Please sign in again and retry.',
      }
    case 401:
      return {
        title: 'Verification failed',
        message:
          'Your sign-in token is invalid or has expired. Please sign in again and repeat the request.',
      }
    default:
      return {
        title: 'Server error',
        message:
          'The request failed with the server response code ' +
          result.statusCode +
          (result.message ? ': ' + result.message : '') +
          '. Please try again later or contact us at ' +
          config.supportEmail +
          '.',
      }
  }
}
