# Brightness management (video player)

Current behaviour of the player brightness, as implemented. Code:
`player/PlayerBrightnessManager.java`, `player/BrightnessDialog.java`,
`player/PlayerController.java` (`scrollIncrementalBrightnessUpdate`),
`player/PlayerActivity.java` (`onResume`, brightness menu),
`browser/MainActivity.java` (`onCreate`).

## Principle: a window override, never the system setting

- NOVA never writes the system brightness (`Settings.System.SCREEN_BRIGHTNESS`;
  the writes in `BrightnessDialog` are commented out) and needs no
  `WRITE_SETTINGS` permission.
- The video brightness is an override on the **player window only**:
  `WindowManager.LayoutParams.screenBrightness`, 0..1, or
  `BRIGHTNESS_OVERRIDE_NONE` (-1) for "follow the system".
- So it applies while the player is in front and nowhere else: the browsing UI,
  other apps and the lock screen keep the system brightness, with no restore
  step needed when leaving the player.

## Stored value

| Preference | Values | Meaning |
| --- | --- | --- |
| `brightness_saved` (int) | -1, or 0..255 | Last video brightness; -1 = system brightness |
| `reset_brightness_on_start` (boolean, default `false`) | | "Remember video brightness." (the key name is the opposite of its meaning: `true` = remember) |

- Every change (dialog slider, system switch, swipe gesture) is applied to the
  window and saved to `brightness_saved` at once.
- `PlayerActivity.onResume()` calls `PlayerBrightnessManager.restoreBrightness()`,
  which re-applies `brightness_saved` to the new player window.

## Lifetime of the video brightness

- **Between videos of the same app session: always remembered**, whatever the
  "Remember" option: each new playback (and each return to the player) restores
  `brightness_saved`.
- **Across app launches: only with "Remember video brightness" on.** When
  `browser/MainActivity` (phone/tablet UI) is started with the option off, it
  resets `brightness_saved` to -1, so the first video of a new session follows
  the system brightness.
- A **recreation** of that activity is not a new launch and keeps the video
  brightness: the reset is skipped when `onCreate()` gets a `savedInstanceState`.
  Recreations come from a configuration change NOVA does not handle itself
  (orientation, e.g. when the portrait screensaver or lock screen covers NOVA
  held in landscape; screen size; dark/light mode) or from a process restore.
  Before this guard, locking the screen with NOVA in front could lose the
  video brightness on unlock. The same guard applies to the `user_paused_video`
  reset of both browser activities (phone/tablet and leanback).
- The reset only happens in `browser/MainActivity.onCreate()`. Starting the
  player directly (open-with from another app) or from the leanback UI does not
  reset it, so the last saved value applies.
- `PlayerBrightnessManager` also observes the process lifecycle and clears its
  static `mBrightness` on `onStop`; that field is only bookkeeping and does not
  change the window or the preference.

## Controls

### Brightness dialog (phone/tablet UI)

- Action bar item "Brightness" (`MENU_BRIGHTNESS_ID`, always shown as an icon),
  added only when the player is not on a TV (`!isPluggedOnTv()`).
- Non-dimmed dialog at the top of the screen, with:
  - **System** switch: on = no override (`-1`, follow the system, including
    auto-brightness); the slider and the checkbox are disabled.
  - **Slider**: 10..255, linear (minimum 10 so the screen can never go black
    and leave the user stuck). Moving it turns the System switch off. Applied
    live.
  - **"Remember video brightness."** checkbox: the same preference as the
    settings entry (`reset_brightness_on_start`).
- When opened, the dialog reads the window override; if none, it shows the
  System switch on and the slider at the system value (or at the minimum when
  the system is in automatic mode).
- While open, it observes `Settings.System.SCREEN_BRIGHTNESS` to keep the slider
  in sync with a change from the notification shade (only the slider moves; the
  override, if any, still wins on the player window).

### Swipe gesture (touch)

- Vertical swipe on the **left half** of the screen; the right half is the
  volume. Ignored within 24 dp of the screen edges (system gestures), needs a
  16 dp travel and an angle within 30° of vertical.
- 31 levels (0..30) on a gamma 2.2 curve (`levelToBrightnessGamma`), so the
  steps feel even to the eye; one level per gesture step.
- Starts from level 10 when there is no override (system brightness), since
  the actual system value is not read.
- A step is applied only if it moves in the swipe direction (avoids jitter
  when rounding).
- The level is shown in the right OSD with the brightness icon, and the
  result is saved like a dialog change (`brightness_saved` = value × 255).

### Settings

- User interface → "Remember video brightness." (summary: "Remember last used
  brightness setting when opening application. Turn off to use system
  brightness."). Removed from the leanback settings
  (`VideoPreferencesCommon`), where the player offers no brightness control.

## TV / leanback

- No brightness menu, no gesture (no touch), no settings entry: the player
  never sets an override, the TV picture settings apply.

## Known quirks (current code, not intended behaviour)

- Gesture level 0 gives an override of exactly 0, saved as 0. The dialog treats
  any value `<= 0` as "no override", so it then shows System on although an
  override is active. The dialog's own minimum is 10/255.
- The two controls use different scales: the dialog is linear (10..255), the
  gesture is gamma 2.2 over 0..30 levels, so a dialog value maps to an uneven
  gesture level.
- The gesture does not start from the actual system brightness (fixed level 10
  when there is no override), so the first swipe step can jump.
- `PlayerBrightnessManager.mBrightness` mixes units (0..255 from the dialog,
  0..30 from the gesture) and is never read.
