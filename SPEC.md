# WebStream Technical Spec

Scope: see FEATURE_PROGRESS.md (geo/proxy removed). minSdk 26, targetSdk 35.

## 1. Geo-Routing — REMOVED
Proxy routing, geolocation spoofing, WebRTC guard, DoH and proxy health checks were removed at the user's request (Nov 2026). Do not re-add.

## 2. Video Sniffer

### Interception (2a)
- `WebViewClient.shouldInterceptRequest`: do not modify, observe only. Record URL, method, request headers, MIME.
- URL regex (case-insens, strip query for ext check):
  `\.(m3u8|mpd|mp4|webm|mkv|m4v|mov|ts)(\?|$)`, plus `/manifest`, `/playlist.m3u8`, `format=m3u8`.
- Content-Type check via a HEAD (through the same proxy) when the URL is ambiguous: `video/*`, `application/vnd.apple.mpegurl`, `application/x-mpegURL`, `application/dash+xml`.
- Drop: segments (`.ts`, `.m4s`, `init.mp4` where a parent manifest exists), < 100 KB bodies, known ad hosts.

### Header capture (2b)
- Store with each candidate: `Referer` (page URL), `User-Agent` (WebView UA), `Cookie` (`CookieManager.getCookie(url)`), `Origin`, `Authorization` if present on the request. `X-Forwarded-For` is only sent if the user sets it explicitly.

### JS hooks (2d)
- Document-start script hooks `fetch`, `XMLHttpRequest.open`, `HTMLMediaElement.src` setter / `<source>`, `MediaSource.addSourceBuffer`, `URL.createObjectURL`.
- Posts via `WebMessageListener` (`addWebMessageListener`, origin-restricted) `{type, url, mime}` to Kotlin.
- Blob/MSE: report `blob:` as "protected stream", resolve to the underlying manifest URL when seen in fetch/XHR logs; otherwise show as undownloadable.
- Embedded players: iframe hooks via `addDocumentStartJavaScript` with `allowedOriginRules = ["*"]`.

### Ad/popup shield (2c)
- Host blocklist (bundled hosts file, updated with app updates), matched in `shouldInterceptRequest` (return empty response).
- Block `window.open` without user gesture; block `onCreateWindow` popups; block cross-origin top-level redirects without gesture.
- Overlay removal: MutationObserver removes fixed full-screen elements with z-index > 9999 that contain no `<video>`.

### Ranking & dedupe (2e)
- Key: normalized URL (no volatile query params like `token`/`expires` when equal path). Rank: manifest > progressive; larger resolution; longer duration.
- Show: type, resolution, duration, size (HEAD `Content-Length`).

### HLS variant picker (2f)
- Parse master playlist (`#EXT-X-STREAM-INF`): `RESOLUTION`, `BANDWIDTH`. List variants; selection maps to a Media3 track override or resolved variant URL for external players.

## 3. Media3 / ExoPlayer

- `DefaultLoadControl.Builder().setBufferDurationsMs(min=30_000, max=90_000, playback=1_500, rebuffer=4_000).setPrioritizeTimeOverSizeThresholds(true)`; target buffer bytes capped at 64 MB.
- `SimpleCache` (LRU, 512 MB) via `CacheDataSource` over the proxy `OkHttpDataSource`, for progressive and HLS segments.
- `DefaultRenderersFactory` with `MediaCodecSelector.DEFAULT`, `setEnableDecoderFallback(true)`, `EXTENSION_RENDERER_MODE_OFF`.
- Decoder fallback (3d): on `ERROR_CODE_DECODER_INIT_FAILED/DECODING_FAILED`, retry with software decoder selector, then notify the user.
- Sources: `HlsMediaSource`, `DashMediaSource`, `ProgressiveMediaSource` chosen by URL/MIME, with captured headers via `DefaultHttpDataSource`-style `setDefaultRequestProperties`.
- Subtitles (3e): sniff `.srt/.vtt` and `<track>` elements; attach via `MediaItem.SubtitleConfiguration`.
- Thermal/battery guard (5c): `PowerManager.getCurrentThermalStatus` (API 29+) and battery level; on `THERMAL_STATUS_MODERATE+` or battery < 15%, cap resolution via `TrackSelectionParameters.setMaxVideoSize`; restore when normal.
- Background audio (5b): `MediaSessionService` owning the player; PiP (5a) via `enterPictureInPictureMode` with `PictureInPictureParams` (aspect ratio from video size, play/pause remote action).
- Casting (7d): Media3 `CastPlayer` (Chromecast); DLNA via UPnP discovery (Cling-type library, sending the stream URL; headers unsupported, flagged to user).

## 4. External Player Intent Protocol

Base: `Intent(ACTION_VIEW).setDataAndType(Uri.parse(url), mime)`.
MIME: `application/x-mpegURL` (m3u8), `application/dash+xml` (mpd), `video/mp4`, `video/webm`, fallback `video/*`.

| Player | Package | Headers / extras |
|---|---|---|
| VLC | `org.videolan.vlc` | `title`; no header extras; use `:http-user-agent=`/`:http-referrer=` via `--sub`-style MRL options only where supported; otherwise warn |
| MX Player | `com.mxtech.videoplayer.ad` / `.pro` | `headers` = `String[]{"Referer", r, "User-Agent", ua, "Cookie", c}`, `title`, `return_result` |
| Just Player | `com.brouken.player` | `headers` string array (same form), `title` |
| mpv-android | `is.xyz.mpv` | URL data; `http-header-fields` via extra where supported; `--http-proxy` not exposed |
| System chooser | — | `Intent.createChooser`, data + MIME only |

- Prefer explicit package; if missing, fall back to chooser. Declare `<queries>` for each package.
- Header-safety (4c): before launch, show a dialog listing headers to forward. Cookie/Authorization are off by default for third-party apps unless the user opts in per launch. 

## 5. UI & Gestures

- **Browser (7a/7c):** M3 top bar: back/forward, URL field, "N Videos Found" badge, country badge, overflow. Tab strip/switcher (7c), bookmarks and history (Room), per-tab proxy state shown globally.
- **Country selector drawer:** `ModalBottomSheet` (see `.claude/rules/android-ui.md`): search, presets, custom proxy form, test (1f), connect/disconnect.
- **Video picker sheet (7b):** ranked list; HLS variants expandable; actions Play / External / Cast / Copy.
- **Full-screen player:** immersive mode; seek bar, play/pause, audio/subtitle/quality, PiP, cast; gestures: left vertical brightness, right vertical volume, double-tap ±10s, horizontal drag seek.
- **Updates (6):** on launch (24h throttle) query GitHub Releases `latest` for `fitzy1590/webstream`; compare `versionCode` tag; dialog "Update Now / Skip Version" (skipped tag stored). Settings "Check for Updates" with `DownloadManager`/OkHttp progress, verify SHA-256 asset checksum, install via `FileProvider` + `ACTION_VIEW` (needs `REQUEST_INSTALL_PACKAGES`).

## 6. Security Notes
- Cleartext HTTP is currently allowed (`usesCleartextTraffic=true`) so the browser can open http sites; revisit with a network security config.
- No analytics. Logs redact URLs' query strings and all credentials.
- Updater verifies checksum.

## 7. Downloads & torrents
- `RangeDownloader`: probe with `Range: bytes=0-0`; if 206, split into 4 MB chunks, N workers (user-chosen 1-32) pull from a shared queue and write at offsets through a SAF `FileChannel`; per-chunk retry. Falls back to a single stream when Range or `openFileDescriptor("rw")` isn't available.
- HLS: sliding window of N segments in flight, written in order; AES-128 decrypted; live/SAMPLE-AES/DRM refused.
- `HttpClients.fast(n)` is HTTP/1.1-only so each thread owns a TCP connection (HTTP/2 would multiplex them onto one).
- `TorrentLauncher`: magnet:/.torrent links open in Flud (`com.delphicoder.flud`) if installed, else any handler via chooser, else offer to install Flud.
