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
| 1a | Country selector + custom HTTP/SOCKS5 | 1 | wip (ProxyNode model+validation done; store/UI todo) | unit: ProxyNode store/encrypt; UI: add/select node |
| 1b | WebView PROXY_OVERRIDE + cleanup | 1 | wip (WebViewProxyManager coded; device test todo) | instrumented: exit IP via proxy; cleared on disconnect |
| 1c | Geolocation spoof JS + coords table | 1 | wip (GeoTable+JS done, unit-tested; WebView injection todo) | unit: table coverage; WebView test page returns mock coords |
| 1d | DoH (Cloudflare/NextDNS/custom) | 2 | todo | unit: resolver w/ MockWebServer |
| 1e | WebRTC leak guard | 1 | wip (JS done; injection todo) | WebView test: no host candidates when proxy on |
| 1f | Proxy health check | 1 | todo | unit: latency/exit-country parse; timeout handled |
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
| 6a | Launch update check + Skip Version | 4 | todo | unit: version compare, skip persisted |
| 6b | Settings update + progress + install | 4 | todo | manual: download, checksum, install prompt |
| 7a | M3 browser bar + counters + badge | 3 | wip (bar+counter+badge coded; device test todo) | UI test: counter/badge states |
| 7b | Video picker sheet + fullscreen transition | 3 | wip (sheet coded; no transition yet) | UI test: select -> player |
| 7c | Tabs, bookmarks, history | 3 | todo | unit: Room DAO; UI: tab switch |
| 7d | Chromecast/DLNA | 4 | todo | manual: cast to device |
| ~~4d~~ | Remember last player per site | — | excluded | — |

## Global verification
- `./gradlew assembleDebug`, `./gradlew test`, `./gradlew check` all pass before marking a stage done.
- No credentials/URL tokens in logs; proxy cleared on disconnect.

## Next action
First testable build (browser + sniffer badge + proxy sheet + in-app player) compiles; NOT yet device-tested. Fix issues from the user's device test first.
Then: 2d JS hooks, 1f health check, SOCKS5 auth forwarder, HEAD MIME check, popup/overlay JS, then Stage 2 (external player launcher, cache, subtitles, 2f, 1d).
Known gaps: no PiP/background audio, no gestures, no external player, HTTP proxy auth via onReceivedHttpAuthRequest untested, cleartext allowed.

Env notes: Android SDK at /opt/android-sdk (`sdk.dir` in local.properties, gitignored); `dl.google.com` allowed in env. Manual DI (no Hilt). AGP 8.7.3, Kotlin 2.0.21, Media3 1.5.1. CI uploads the debug APK artifact.