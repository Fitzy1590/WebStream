---
paths: ["app/src/main/java/**/*.kt", "composeApp/src/**/*.kt"]
---
# Android UI rules

## Adaptive layout (Material 3)
- Use `WindowSizeClass`: Compact = single pane + bottom sheets; Medium/Expanded = browser + side panel (video list/country selector).
- Browser bar: URL field, star, overflow menu; chips: "N Videos Found" (opens video sheet), auto-play, ad-block.
- Honor insets (`WindowInsets.safeDrawing`); no hard-coded padding for system bars.
- Stateless composables; hoist state to ViewModel; `collectAsStateWithLifecycle`.

## Video picker bottom sheet
- Ranked candidates (resolution, type, duration); HLS variant picker (2f); each row has explicit Play / Download / Cast buttons.
- Expand to full-screen player via shared-element-style transition.

## Player gestures & state
- Horizontal drag = seek preview; left vertical = brightness; right vertical = volume; double-tap sides = ±10s.
- Gestures exposed as an explicit state (Idle/Seeking/Volume/Brightness); suppress when controls locked.
- Auto-hide controls after 3s; keep screen on only while playing.

## Picture-in-Picture lifecycle safety
- Enter PiP in `onUserLeaveHint` only if playing; set `setAutoEnterEnabled` on API 31+.
- Hide custom UI in `onPictureInPictureModeChanged`; do not release the player on PiP.
- Release the player in `onStop` only when not in PiP and not backgrounded for audio; service owns background audio.
- Handle activity recreation: player lives in ViewModel/service, never in composition.
