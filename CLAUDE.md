# WebStream (`com.fitzy.webstream`)
Android browser that sniffs web video, geo-routes via proxy, plays in Media3, or hands off to external players.
Specs: `SPEC.md` (design) · `FEATURE_PROGRESS.md` (backlog/state). Read progress file first after `/clear`.

## Build & Test
- Debug build: `./gradlew assembleDebug`
- Unit tests: `./gradlew test`
- Verify: `./gradlew check`
- SDK: minSdk 26, targetSdk 35, Kotlin + Jetpack Compose + Material 3

## Architecture (clean, package `com.fitzy.webstream.*`)
- `ui/` Compose screens, browser bar, bottom sheets, player UI. No business logic.
- `sniffer/` WebView engine: request interception, JS hooks, candidate dedupe/ranking.
- `proxy/` Proxy store, `PROXY_OVERRIDE`, geo-coordinate table, DoH, WebRTC guard, health check.
- `player/` Media3 pipeline, load control, cache, decoder fallback, PiP/background service.
- `network/` Header bundle, proxy-aware data sources, external-player intent dispatcher, updater.
- `adblock/` ABP-syntax filter engine (AdEngine), resource stubs (IMA/GPT), in-page shield JS, list manager.
- `data/` Settings, session cleaner, (later) bookmarks/Room.
- Dependency direction: ui -> (sniffer|proxy|player|network) -> domain models. Never ui <- engine.

## Approved scope
See FEATURE_PROGRESS.md. All ★ MVP + extras 1d,1e,1f,2d,2e,2f,3d,3e,4c,5c,7c,7d. NOT 4d.

## Gotchas
- Keep Compose modular: stateless composables, state hoisted to ViewModels.
- One isolated ExoPlayer per screen/service owner; release in `onStop`/service destroy.
- `PROXY_OVERRIDE` is WebView-only: ExoPlayer needs its own proxy data source; most external players ignore app proxy.
- Always clear proxy override (`clearProxyOverride`) on disconnect and on process teardown.
- Geolocation spoofing is JS-only; it does not change server-side IP geolocation.
- External intents: header passing is opt-in per launch; warn before sending Cookie/Authorization (4c).
- Proxy credentials only in EncryptedSharedPreferences; never log URLs with tokens or credentials.
- Capture headers at sniff time (Referer, UA, Cookie); streams often fail without them.
- Never commit keystores or `.env`; deny rules in `.claude/settings.json`.

## Token hygiene
- Keep this file < 200 lines. Short outputs. No file dumps.
- Delegate broad repo exploration to subagents.
- Update `FEATURE_PROGRESS.md` after each component; `/clear` at ~80% context.
