# Browser extension protocol (version 1)

How the Kairos Brave/Chrome extension talks to the Kairos app on the same PC. The extension is in `extension/`, the listener in `desktop/` (package `browser`). This page is the contract between them.

## Rules

- The app listens on `127.0.0.1` only, never `0.0.0.0`, never the network. Default port `47821`.
- Every request carries `Authorization: Bearer <pairing code>`. The app makes the code once (random, at least 128 bits), shows it in Settings, and answers `401` to anything else. This stops other programs, and web pages, from feeding it fake sites.
- The app answers no cross-site requests (no CORS headers). The extension is allowed by its own `host_permissions`, a web page is not.
- The extension sends nothing when paused, when the person is away (3 minutes without input and the front tab silent, or the screen locked), when the front window is not Brave, when the page is not an ordinary website, when the site is on the never-record list, or for a private window (unless that is switched on).

## Calls

### `GET /v1/ping`
Used by "Test the connection". `200` with `{"app":"Kairos","protocol":1}`. `401` when the code is wrong.

### `POST /v1/heartbeat`
Body (JSON), sent when the tab, window or idle state changes, and every 30 seconds while nothing changes:

| field | meaning |
|---|---|
| `v` | protocol version, `1` |
| `ts` | when it was taken, milliseconds since 1970 |
| `site` | host name, lower case, e.g. `www.example.com` |
| `audible` | the tab is playing sound |
| `private` | only present, and `true`, for a private window |
| `url` | only in "page" mode (address without ?query and #part) and "full" mode (everything) |
| `title` | only in "page" and "full" modes |

Answers `200` with `{"extension":"0.1.70"}` (or `204` when the app has no extension folder) on success, `401` bad code, `400` bad body.

The version is the one in the app's extension folder (`%APPDATA%\Kairos\extension`). An extension whose own version differs reloads itself, once for each new version. That picks up the new files only when it was loaded from that folder.

## How the app should use it

A heartbeat means "this site was in front at `ts`". The app joins heartbeats into visits the same way it joins window readings into blocks: a visit goes on while heartbeats for the same site keep arriving, and ends when the site changes or no heartbeat comes for about 75 seconds (2.5 beats). Time after the last beat is not counted, so a crashed browser never makes a day-long visit.

## Not verified

The extension's rules are unit-tested with plain Node. Updating itself was tried in Chromium (loaded unpacked, Developer mode on): it reloaded to the new version and kept sending. It has not been loaded into a real Brave yet. How the service worker wakes up after Brave has been closed for a long time, and whether "Allow in private" behaves as described, need a real try.
