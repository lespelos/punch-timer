# One settings page instead of three — design spec

**Issue:** [#122](https://github.com/lespelos/punch-timer/issues/122) (UX issue of epic #4; follows #112–#114, #121)
**Date:** 2026-12-25
**Design reference:** issue mockups (`settings`, `settings-warning-sheet`, `settings-dark`) and `docs/design/Maquette_PunchTimer.html`

## Problem

Settings are split over `SettingsHubScreen` → `MusicSettingsScreen` / `AppSettingsScreen`. The warning offset is a raw number field (keyboard), and labels such as "Duck audio for cues" are jargon.

## Design

One route, `settings` (`SETTINGS_ROUTE`), replaces `settings_hub`, `settings/music` and `settings/app`. Home's gear opens it directly (one tap).

### Content (English copy from the issue)

| Group | Label | Supporting text | Control | Setting |
|---|---|---|---|---|
| Sound cues | Bell and beeps | Start, end and warning | Switch | `cueSoundsEnabled` |
| Sound cues | Lower the music | While a cue plays | Switch (disabled when bell and beeps is off) | `duckingEnabled` |
| Sound cues | Voice announcements | "Round 3", "Rest" | Switch | `ttsEnabled` |
| Sound cues | Warning | Before a round or rest ends | Value `10 s` + chevron, opens sheet | `warningOffsetMs` |
| During the workout | Vibration | Phase changes and warning | Switch | `hapticsEnabled` |
| During the workout | Keep screen on | While the workout is displayed | Switch | `keepScreenOnEnabled` |
| During the workout | Pause during calls | The workout resumes on its own | Switch | `pauseOnCallEnabled` |
| During the workout | Workout notification | Round and time left | `On` / `Off` + chevron (API 33+ only) | system permission |
| App | Theme | – | Segmented System / Light / Dark | `theme` |
| App | Language | – | Value + chevron, opens sheet (System default, English) | app locale |

"Pause music" is **not** on this page (maintainer decision 2026-12-24); `pauseDuringRest` / `pauseDuringWork` keep their stored values and Home / `MediaKeyMusicController` keep using them. The two `updatePauseDuring*` repository functions stay (the Home selector uses `updateMusicPauseMode`; they remain tested API).

### Components

- `SettingsViewModel` (replaces `AppSettingsViewModel` and `MusicSettingsViewModel`): one `SettingsUiState`, loaded once from `appSettings`, `musicSettings`, `workoutConfig` and `hasRequestedNotificationPermission`; one `on<Field>Changed` per field writing through immediately (optimistic state, then repository), same pattern as before. The warning offset is stored in ms as before.
- `SettingsLogic.kt` (pure, JVM-tested): `WARNING_CHOICES_SECONDS = [0, 5, 10, 15, 30]`, `warningChoicesMs(currentMs)` (the list, plus the current value if it is not in the list, so an off-list value such as 12 s is shown selected and kept until another is picked), `warningSummary(ms)` (`None` for 0, else `N s`; non-whole seconds keep one decimal).
- `SettingsScreen` (stateful: Hilt VM, notification permission, locale) + stateless `SettingsScreenContent(uiState, notificationsOn, languageTag, callbacks)` for previews.
- Rows (`SettingsComponents.kt`): `SettingsSection` (red title, `primary`), `SettingsSwitchRow(label, supporting, checked, enabled)` and `SettingsValueRow(label, supporting, value)`. The whole row is the touch target (`Modifier.toggleable(role = Role.Switch)` / `clickable(role = Role.Button)`); the `Switch` itself has no click handler so TalkBack reads one item per row: label, supporting text, state. Min height 56dp (≥ 48dp target), rows wrap at 200% font scale; the page scrolls.
- `SettingsOptionSheet` (`ModalBottomSheet`, look of `DurationPickerSheet`): title, optional explanation, options as selectable rows (selected = card colour + check). A tap saves and closes. Used for Warning (`None`, `5 seconds` … `30 seconds`) and Language.
- Theme: `SingleChoiceSegmentedButtonRow` with `selectedSegmentColors()`, as before (same ink/blush selected pair as the Home chips).
- Lower the music: `enabled = cueSoundsEnabled`; the stored value is never changed by the other switch.
- Notification row: existing logic kept (ask, or open the system settings after a refusal; refresh on resume). When already granted a tap opens the system notification settings so the user can turn it off. Hidden below Android 13.
- Language: only `System default` and `English`; the row shows the current one, a pick applies it with `AppCompatDelegate` and recreates the activity as before.

### Removed

`SettingsHubScreen`, `MusicSettingsScreen`, `AppSettingsScreen`, both old ViewModels/UiStates and their tests, the routes `settings_hub`, `settings/music`, `settings/app`, and the strings only they used.

## Tests (JVM)

- `SettingsLogicTest`: choices list, off-list value kept and sorted in, `None`/`N s` summary.
- `SettingsViewModelTest` (ports the two old ViewModel tests): every field loads from persisted values (including an off-list 12 s warning), every change persists, `pauseDuringRest` / `pauseDuringWork` are left untouched by every change, ducking value untouched when cue sounds are switched off, notification-requested flag.
- Compose layout, 200% font scale, 360 × 640dp, TalkBack, the sheet and the permission flow have no fake seam: pending device verification (see PR checklist).

## Out of scope

French translation; new settings; Pause music on this page.
