/**
 * Network types are the same as the backend ones:
 * see backend/models/usernetwork.go (GoogleString, VKIDString, YandexIdString, TelegramString)
 */
export type NetworkType = 'google' | 'vkid' | 'yandexid' | 'telegram'

/** A verified identity: a social network token and info to display it to the user */
export interface AuthSession {
  network: NetworkType
  token: string
  /** Human readable description of the verified account, for example a name or a network user id */
  label: string
}

/** The result of the /api/auth/social/{networkType}/delete request */
export interface DeleteResult {
  ok: boolean
  statusCode?: number
  /** An error message from the server if any */
  message?: string
}
