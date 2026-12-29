# Onboarding redesign — design spec

**Issue:** [#125](https://github.com/lespelos/punch-timer/issues/125) (UX issue of epic #4; builds on #121 dark theme, #124 notification)
**Date:** 2026-12-29
**Design reference:** issue mockups (`screens/onboarding-music.png`, `screens/onboarding-notifications.png`, French; English copy from the issue)

## Problem

`OnboardingUspPage` and `OnboardingPermissionPage` are text only, and on page 1 `Skip` and `Next` do the same thing.

## Design

### Page 1 — music

- Top: three full-height bands side by side, `Round 1` (`phaseColor(WORK)`), `Rest` (`phaseColor(REST)`), `Round 2` (work). White sound bars
  (rounded, varying heights) centred in the red bands, five still white dots in the green one; captions `Music` / `Silence` / `Music` at the bottom.
- Title `Your music follows your rounds` (Barlow Condensed bold), text `PunchTimer pauses it during rest and brings it back for the next round.
  No need to touch your phone.`
- One button `Next`. `Skip` is removed.

### Page 2 — notifications

- Top: ink area with a clock (`18:42`, Barlow Condensed) and a sample workout notification drawn in Compose: app name, title and text are the
  **real notification strings** (`workout_notification_title_running`, `workout_notification_text_next_rest`, `Pause`, `Stop`) so the sample
  cannot drift from #124; a progress bar in `PhaseWork` showing the time left (2:17 of 3:00), like the real one.
  The card is white with ink text in both themes (the area behind it is ink in both).
- Title `Keep an eye on the timer`, text `Turn on notifications to see the round and time left without opening the app.`
- `Turn on notifications` (filled, `mainButtonColors`) and `Not now` (text button).

Both pages show a two-dot page indicator (active = red pill, inactive = outline dot).

### Behaviour

- Unchanged: shown once; page 2 only on Android 13+. Below that `Next` completes the onboarding and the indicator is hidden
  (`onboardingPageCount(sdkInt)` = 1).
- Granting, refusing the system dialog and `Not now` all complete to Home (existing).
- New: system back on page 2 returns to page 1 (`OnboardingViewModel.onBackFromPermissionPage()`, `BackHandler` enabled only on page 2). On page 1
  back keeps its default behaviour (leaves the app).
- Illustrations are decorative and static (hidden from TalkBack with `clearAndSetSemantics`); the indicator is read as `Page 1 of 2`.

### Layout / accessibility

Column: illustration (flexible height, min 96 dp, max ~340 dp), then scrollable text block, then the actions outside the scroll area. The
illustration takes the leftover space, so it shrinks before the text; the text scrolls at 200 % font / 360 × 640 dp and the buttons stay
reachable. Buttons ≥ 48 dp (main button 56 dp).

## Out of scope

French translation; changing the music setting during onboarding; animating the illustrations.

## Verification

JVM tests: `onboardingPageCount`, sample progress fraction, ViewModel back navigation. Previews: light and dark for both pages (the existing dark
previews are updated). On device (pending): visual match with the mockups, 360 × 640 dp and 200 % font, TalkBack, back on page 2, Android 12 flow.
