# WebStream Technical Spec

Scope: all ★ MVP + extras 1d,1e,1f,2d,2e,2f,3d,3e,4c,5c,7c,7d (4d excluded). minSdk 26, targetSdk 35.

## 1. Geo-Routing

### Proxy model
```kotlin
data class ProxyNode(id, label, countryCode, type: HTTP|SOCKS5, host, port, username?, password?)
```
- User-supplied nodes only; presets are a JSON format (`countryCode`, host, port, type) with no bundled free proxies.
- Credentials in `EncryptedSharedPreferences` (Keystore-backed). Never logged.

### WebView `PROXY_OVERRIDE`
- Check `WebViewFeature.isFeatureSupported(PROXY_OVERRIDE)`; else show "proxy unsupported" and block browsing in proxy mode (fail closed, no silent direct traffic).
- `ProxyController.getInstance().setProxyOverride(ProxyConfig.Builder().addProxyRule("http://host:port"|"socks5://host:port").build(), executor, onApplied)`.
- Authenticated proxies: handle via `WebViewClient.onReceivedHttpAuthRequest` (HTTP) ; SOCKS5 auth unsupported by Chromium, so route via an in-app local forwarder (127.0.0.1) that performs upstream auth.
- Disconnect: `clearProxyOverride`, reload tabs, clear proxy-bound cache. Also clear on app teardown.
- Bypass rules: `addBypassRule("localhost")`, and the update host (GitHub) goes direct.

### Geolocation spoofing
- Table `countryCode -> (lat, lon, accuracy)` (capital city centroid + small jitter).
- Injected at `document_start` (`WebViewCompat.addDocumentStartJavaScript`) overriding `navigator.geolocation.getCurrentPosition/watchPosition`; also override `Intl.DateTimeFormat().resolvedOptions().timeZone` and `navigator.language` to match the country.
- WebView geolocation permission prompt auto-granted only when spoofing is on.
- Limitation: JS-level only; does not alter server-side IP geolocation.

### DoH (1d)
- OkHttp `DnsOverHttps` for app-originated traffic (player, health check, updater). Providers: Cloudflare, NextDNS (user ID), custom URL.
- WebView DNS: with a proxy active, the proxy resolves (SOCKS5h / HTTP CONNECT), so no leak. Without proxy, WebView uses system DNS; DoH there is best-effort and documented as such.

### WebRTC leak guard (1e)
- Document-start JS stubs `RTCPeerConnection` (or forces `iceTransportPolicy:'relay'`) when proxy is active.
- Toggle in settings; default on when proxy active.

### Health check (1f)
- Before connect: HTTPS GET to a lightweight IP-echo endpoint through the node (5s timeout). Report latency, exit IP, exit country. Warn if exit country != selected.

### ExoPlayer proxy integration
- `OkHttpDataSource.Factory` with `OkHttpClient.proxy(Proxy)` / `ProxySelector`, plus `Authenticator` for credentials; DoH `dns`.
- HLS/DASH: the same factory is used for manifest and segments so every request goes through the proxy.
- Player proxy state follows the global proxy state; changing it rebuilds the data source factory and re-prepares at the current position.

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
- Header-safety (4c): before launch, show a dialog listing headers to forward. Cookie/Authorization are off by default for third-party apps unless the user opts in per launch. Never put credentials of the proxy in the intent.
- Proxy: external players do not inherit app proxy. UI states this. If a proxy is active, offer "Play in-app instead" (default) or "Continue anyway".

## 5. UI & Gestures

- **Browser (7a/7c):** M3 top bar: back/forward, URL field, "N Videos Found" badge, country badge, overflow. Tab strip/switcher (7c), bookmarks and history (Room), per-tab proxy state shown globally.
- **Country selector drawer:** `ModalBottomSheet` (see `.claude/rules/android-ui.md`): search, presets, custom proxy form, test (1f), connect/disconnect.
- **Video picker sheet (7b):** ranked list; HLS variants expandable; actions Play / External / Cast / Copy.
- **Full-screen player:** immersive mode; seek bar, play/pause, audio/subtitle/quality, PiP, cast; gestures: left vertical brightness, right vertical volume, double-tap ±10s, horizontal drag seek.
- **Updates (6):** on launch (24h throttle) query GitHub Releases `latest` for `fitzy1590/webstream`; compare `versionCode` tag; dialog "Update Now / Skip Version" (skipped tag stored). Settings "Check for Updates" with `DownloadManager`/OkHttp progress, verify SHA-256 asset checksum, install via `FileProvider` + `ACTION_VIEW` (needs `REQUEST_INSTALL_PACKAGES`).

## 6. Security Notes
- Cleartext HTTP is currently allowed (`usesCleartextTraffic=true`) so the browser can open http sites; revisit with a network security config.
- No analytics. Logs redact URLs' query strings and all credentials.
- Updater always connects direct (not via user proxy) and verifies checksum.
