# WebStream (`com.fitzy.webstream`)
Android browser that sniffs web video, blocks ads, plays in Media3, downloads (multi-connection), casts to TV, or hands off to external/torrent apps.
Specs: `SPEC.md` (design) · `FEATURE_PROGRESS.md` (backlog/state). Read progress file first after `/clear`.

## Build & Test
- Debug build: `./gradlew assembleDebug`
- Unit tests: `./gradlew test`
- Verify: `./gradlew check`
- SDK: minSdk 26, targetSdk 35, Kotlin + Jetpack Compose + Material 3

## Architecture (clean, package `com.fitzy.webstream.*`)
- `ui/` Compose screens, browser bar, bottom sheets, player UI. No business logic.
- `sniffer/` WebView engine: request interception, JS hooks, candidate dedupe/ranking.
- `player/` Media3 pipeline, load control, cache, decoder fallback, PiP/background service.
- `network/` HttpClients, RangeDownloader/Downloader (+service), CastRelay/CastController, TorrentLauncher, (later) external-player dispatcher, updater.
- `adblock/` ABP-syntax filter engine (AdEngine), resource stubs (IMA/GPT), in-page shield JS, list manager.
- `data/` Settings, session cleaner, (later) bookmarks/Room.
- Dependency direction: ui -> (sniffer|proxy|player|network) -> domain models. Never ui <- engine.

## Approved scope
See FEATURE_PROGRESS.md. Proxy/geo-routing/geo-spoofing/DoH were REMOVED by the user (do not re-add). NOT 4d.

## Gotchas
- Keep Compose modular: stateless composables, state hoisted to ViewModels.
- One isolated ExoPlayer per screen/service owner; release in `onStop`/service destroy.
- External intents: header passing is opt-in per launch; warn before sending Cookie/Authorization (4c).
- Downloads: HTTP/1.1 client on purpose (one TCP connection per thread); RangeDownloader writes chunks by offset via SAF file descriptor.
- Capture headers at sniff time (Referer, UA, Cookie); streams often fail without them.
- Never commit keystores or `.env`; deny rules in `.claude/settings.json`.

## Token hygiene
- Keep this file < 200 lines. Short outputs. No file dumps.
- Delegate broad repo exploration to subagents.
- Update `FEATURE_PROGRESS.md` after each component; `/clear` at ~80% context.
