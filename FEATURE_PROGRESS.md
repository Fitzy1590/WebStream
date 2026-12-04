# FEATURE_PROGRESS

State file for `/clear` resets. Update after each component. Status: `todo` / `wip` / `done`.
Defaults: updates via GitHub Releases (`fitzy1590/webstream`), user-supplied proxies, minSdk 26 / target 35.

## Stages
0. Project scaffold (Gradle, Compose, manual DI, packages) — done (check + assembleDebug pass)
1. proxy/ + sniffer/ core — todo
2. player/ + network/ — todo
3. ui/ — todo
4. updater, polish, hardening — todo

## Backlog (approved)
| ID | Feature | Stage | Status | Verify |
|---|---|---|---|---|
| 1a | Country selector + custom HTTP/SOCKS5 | 1 | removed (user request) | unit: ProxyNode store/encrypt; UI: add/select node |
| 1b | WebView PROXY_OVERRIDE + cleanup | 1 | removed (user request) | instrumented: exit IP via proxy; cleared on disconnect |
| 1c | Geolocation spoof JS + coords table | 1 | removed (user request) | unit: table coverage; WebView test page returns mock coords |
| 1d | DoH (Cloudflare/NextDNS/custom) | 2 | removed (user request) | unit: resolver w/ MockWebServer |
| 1e | WebRTC leak guard | 1 | removed (user request) | WebView test: no host candidates when proxy on |
| 1f | Proxy health check | 1 | removed (user request) | unit: latency/exit-country parse; timeout handled |
| 2a | shouldInterceptRequest sniffing | 1 | wip (matcher+client done, unit-tested; HEAD MIME check todo) | unit: regex/MIME fixtures |
| 2b | Header capture/forwarding | 1 | wip (HeaderCapture done, unit-tested) | unit: candidate stores Referer/UA/Cookie |
| 2c | Ad/popup shield | 1 | wip (host blocklist done; popup/overlay JS todo) | unit: host match; popup w/o gesture blocked |
| 2d | JS hooks fetch/XHR/MSE | 1 | todo | WebView test: hook posts events |
| 2e | Dedupe + ranking | 1 | wip (dedupe/rank done, unit-tested; size/duration todo) | unit: dedupe/rank fixtures |
| 2f | HLS variant picker | 2 | todo | unit: master playlist parser |
| 3a | Media3 + proxy data source + HW codec | 2 | wip (in-app player + proxy OkHttp source; device test todo) | instrumented: HLS/DASH/MP4 through proxy |
| 3b | LoadControl + SimpleCache | 2 | todo | unit: config values; cache hit on replay |
| 3c | Gestures | 3 | todo | UI test: gesture state machine |
| 3d | Software decoder fallback | 2 | todo | unit: fallback on decoder error |
| 3e | Subtitle sidecar | 2 | todo | unit: sniff srt/vtt; track attached |
| 4a | External player action sheet | 2 | todo | unit: intent per package; fallback chooser |
| 4b | ACTION_VIEW packaging + MIME + headers | 2 | todo | unit: extras array shape (MX/Just) |
| 4c | Header-safety warning | 2 | todo | unit: Cookie/Auth excluded by default |
| 5a | PiP | 3 | todo | manual+UI: enter/exit w/o player release |
| 5b | Background audio service | 3 | todo | manual: audio continues, notification controls |
| 5c | Thermal/battery guard | 3 | todo | unit: thresholds cap/restore resolution |
| 6a | Launch update check + Skip Version | 4 | done (daily silent check, skip persisted) | unit: version compare, skip persisted |
| 6b | Settings update + progress + install | 4 | wip (menu "Check for updates", SHA-256 verify, system installer; needs public repo + same signing key) | manual: download, checksum, install prompt |
| 7a | M3 browser bar + counters + badge | 3 | wip (bar+counter+badge coded; device test todo) | UI test: counter/badge states |
| 7b | Video picker sheet + fullscreen transition | 3 | wip (sheet coded; no transition yet) | UI test: select -> player |
| 7c | Tabs, bookmarks, history | 3 | wip (bookmarks home + star + history coded; no tabs yet) | unit: Room DAO; UI: tab switch |
| 7d | Chromecast/DLNA | 4 | wip (Cast SDK + LAN relay w/ headers/proxy; relay unit-tested, Cast untested on device) | manual: cast to device |
| 15a | Download engine: N-thread segmented ranges (HTTP/1.1, 1 conn/thread), HLS sliding window, speed display | 2 | wip (RangeDownloader unit-tested w/ mock server; SAF + device test todo) | unit + manual |
| 15b | Torrent hand-off (magnet / .torrent -> Flud or any app) | 2 | wip (coded; device test todo) | manual |
| 15c | Video list rows: explicit Play / Download / Cast buttons | 3 | wip | manual |
| 8a | Video size in list + largest first (HEAD / HLS estimate) | 2 | wip (coded+unit-tested; device test todo) | unit: HlsParser, registry sort |
| 8b | Player: swipe short-seek + custom double-tap seconds per side | 3 | wip (coded; device test todo) | manual |
| 16a | Player: HUD fully hidden during playback; tap shows controls + progress bar instantly (no double-tap delay), auto-hide 3 s, immersive mode, keep-screen-on while playing | 3 | wip (coded; unit: TapTracker/ControlsPolicy; device test todo) | manual |
| 16b | Instant seek: live scrub (throttled CLOSEST_SYNC seeks) from seek bar + swipe, 1 s start / 2.5 s rebuffer thresholds, media cache opened off-main at launch | 2 | wip (coded; device test todo) | manual: scrub feel, time-to-first-frame |
| 16c | Cleaner UI: dark Slate/Teal/Emerald/Amber theme, icons instead of emoji, forced-dark system bars | 3 | wip (coded; device test todo) | manual |
| 8c | Force highest quality, CLOSEST_SYNC seek, 60s back buffer, SimpleCache | 2 | wip (coded; device test todo) | manual: seek speed, quality |
| 14a | Auto-play main video on navigation (policy + chooser fallback + toggle) | 3 | wip (coded, 7 policy tests; device test todo) | unit: AutoPlayPolicy |
| 14b | Player: quality/speed dialog, network retry, audio focus/noisy, 6x load retries | 3 | wip (coded; device test todo) | manual |
| 8d | Auto clear cache/cookies on close + exit dialog | 3 | wip (coded; device test todo) | manual |
| 9a | Aggressive ad blocker (ABP rules + cosmetic + scriptlets, own engine) | 2 | wip (engine+tests done, 31 unit tests pass; list download + real-site test todo) | unit: rule matcher fixtures |
| 9b | Ad inspect/auto-skip + IMA/ad-gate stub so video starts without ads | 2 | wip (IMA/GPT stubs, skip-button + fast-forward JS, YouTube prune coded; real-site test todo) | WebView test pages |
| 10a | Tabs (multi WebView) + long-press link/video -> new tab | 3 | todo | UI test |
| 10b | Playlists: one-tap add + Add all in video list, paste-links bulk add, persisted named playlists (SQLite v2), Play all, Prev/Next + in-player playlist panel, autoplay-next toggle, sliding source window for long lists, skip dead links | 3 | wip (coded; 10 unit tests on window/title/link parsing, SQL checked against SQLite; device test todo) | manual: add 100+ videos, play through, jump, error skip |
| 10c | Bookmarks + favourites | 3 | todo | Room DAO test |
| 11a | Ping-sorted countries + remember last + auto-fill best node (source: user subscription/list URL) | 2 | removed (user request) | unit: ranking |
| 12a | Video upscaling: GL sharpen/Lanczos shader via Media3 effects, toggle | 3 | todo (approved) | manual |
| 13a | Download manager (MP4/HLS) | 4 | wip (progressive + HLS incl. AES-128, quality pick, SAF folder remembered; device test todo) | manual |
| 13b | Desktop mode + UA switcher | 3 | todo (approved) | manual |
| 13c | Per-site proxy rules | 3 | removed (user request) | unit: rule resolve |
| 13d | Seek thumbnails + sleep timer | 3 | todo (approved) | manual |
| ~~4d~~ | Remember last player per site | — | excluded | — |

## Global verification
- `./gradlew assembleDebug`, `./gradlew test`, `./gradlew check` all pass before marking a stage done.
- No credentials/URL tokens in logs; proxy cleared on disconnect.

## Next action
Build 7: proxy/geo/DoH removed; multi-thread downloads; torrent hand-off; Play/Download buttons. Device-test, then tabs (10a/b), PiP/background audio, sharpen shader (12a), 13b/13d.
Untested on device: SAF writes (openFileDescriptor rw), foreground notifications, Cast, torrent intents.
Env notes: Android SDK at /opt/android-sdk (`sdk.dir` in local.properties, gitignored); `dl.google.com` allowed in env. Manual DI. AGP 8.7.3, Kotlin 2.0.21, Media3 1.5.1. CI uploads debug APK.