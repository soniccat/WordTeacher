# service_auth: Mongo Collections

[← backend.md](../backend.md) · [api.md](../api.md)

service_auth owns the `users` database. Only the user's network ids are stored here — no emails, names or any other personal data.

## users.users

A document per registered user.

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | user id (hex string in the API) |
| `networks` | array of sub-documents | social identities of the user |
| `networks[].type` | int | 0 = Google, 1 = VKID, 2 = YandexId, 3 = Telegram |
| `networks[].networkUserId` | string | provider-specific user id |

No indexes are created by the service; lookups are done by `networks: {$elemMatch: {type, networkUserId}}`.

## users.authTokens

Word Teacher token pairs, one document per device (inserting a new pair for a device deletes the previous one).

| Field | Type | Meaning |
|---|---|---|
| `_id` | ObjectID | generated on insert |
| `userId` | string | `users.users._id` hex |
| `networkType` | int | 0..3 as above |
| `accessToken` | sub-document | `{value: string (UUID), expirationDate: date}` — 1 hour lifetime |
| `refreshToken` | sub-document | `{value: string (UUID), expirationDate: date}` — 3 day lifetime |
| `deviceType` | string | `android` or `desktop` |
| `deviceId` | string | client device id |
| `version` | string | app version |

No indexes are created by the service.

Note: the current session state (tokens, device, app version) is kept in Redis under the `session` cookie, not in Mongo — this collection is the persistent copy.
