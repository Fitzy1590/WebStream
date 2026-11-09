---
paths: ["app/src/main/java/**/*.kt", "composeApp/src/**/*.kt"]
---
# Android UI rules

## Adaptive layout (Material 3)
- Use `WindowSizeClass`: Compact = single pane + bottom sheets; Medium/Expanded = browser + side panel (video list/country selector).
- Browser bar: URL field, "N Videos Found" badge (tap opens video sheet), country badge ("🇺🇸 US Proxy Active"). Tap badge opens location sheet.
- Honor insets (`WindowInsets.safeDrawing`); no hard-coded padding for system bars.
- Stateless composables; hoist state to ViewModel; `collectAsStateWithLifecycle`.

## Location selector bottom sheet
- `ModalBottomSheet`: search, preset list, "Custom proxy" entry, connection test result (1f), Disconnect button.
- Show connecting/error/active states; never block the browser while testing.
- Never display proxy passwords; mask credentials.

## Video picker bottom sheet
- Ranked candidates (resolution, type, duration); HLS variant picker (2f); actions: Play, External Player, Copy URL.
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
