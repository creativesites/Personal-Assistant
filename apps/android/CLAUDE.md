# apps/android: agent guide

This is the native Kotlin / Jetpack Compose app (`app.zuri.android`). It is the app the owner runs on
their phone, and it is "almost done". `README.md` holds the milestone status, the modules and the build
commands. This file covers the rules for UI work and how to work on the owner's Mac. For the React
Native app (`com.zuri.app`), see `apps/mobile/CLAUDE.md` instead.

## Read first
- Look: the app is **Zuri Town** (day and dusk, warm and playful). The rules below are the source of
  truth for Compose screens; `docs/ZURI_TOWN.md` covers the 3D town. `docs/MOBILE_UNIVERSE_DESIGN.md`
  now describes the React Native app only: "spec §n" comments in this app's code still point into it
  for screen structure, not for colours, names or scenery. The web Design System in the root
  `CLAUDE.md` does **not** apply here.
- Plan and decisions: `docs/mobile/IMPLEMENTATION_PLAN.md`, `docs/mobile/DECISIONS.md` and `docs/mobile/SCREEN_MAP.md`.
- Branch: work on `main` (root `CLAUDE.md`). Run `git pull` before you start; cloud sessions push to
  `main` too.

## UI rules (the town kit, `core/ui/.../town/`)
- **Every screen sits in the town.** `TownBackground` (in `Root.kt`) draws the sky and hills. Surfaces
  are `glass()` or `deepCard()`, never opaque Material `Surface`s or `Scaffold` backgrounds.
- **Headers.** Use `TownHeader(eyebrow, title, onBack?, trailing)` for hubs, or `DetailTopBar`, which
  delegates to it: its subtitle becomes the eyebrow. Don't hand-roll a title row. Write eyebrows as
  short phrases ("Make Zuri yours"), not instructions.
- **Buttons.** Use `LaunchButton` for the primary action and `GhostButton` for secondary actions. Never
  use Material `Button` or `OutlinedButton`.
- **Colour.** Use `Zuri.town.*` (`ink`, `inkSoft`, `inkMuted`, `primary`, `primarySoft`, `brook`,
  `leaf`, `coral`, `marigold`, `paper`, `card`). Give text an explicit colour wherever it isn't plain
  body text. Both day and dusk must read well: check `_light` screenshots as well as `_dark`.
- **Shared pieces.**
  - `TownHero` and `Wordmark` make up the hero on the lock screen and the onboarding welcome.
  - `CountTile` is the count tile used by Today and Memory.
  - `Village` draws a ring of places around a centre; `drawHouse`, `drawStall`, `drawTree` and `drawPip`
    (or `Pip`) draw the scenery.
  - `Face` (a person), `LivePill`, `TownChip`, `Eyebrow`, `LoadingOrb`, `rise()` and `tiltClickable()`
    are the smaller building blocks.

  Reuse these rather than copying them into a feature module.
- **Motion.** Every loop goes through `loop()`, so the owner's motion setting and Android's Remove
  animations both apply. Don't create a raw `rememberInfiniteTransition`.
- **Touch targets** are at least 44dp. Don't use phone-specific sizes: size from `BoxWithConstraints`
  (see `LockScreen`).
- **Words.** Plain and warm. Nothing that guilts: no streaks to lose, no "you're behind".

## Zuri Town (`feature/town`)
The 3D town is a Godot 4 game, not Compose, so the rules above don't apply inside it. Read
`docs/ZURI_TOWN.md` before touching it. `:townpreview` installs the town alone with invented people.

## Screenshots (Roborazzi)
- Each screen with a test has baselines in `<module>/src/test/screenshots/`. When you change a screen,
  re-record that module and **look at the PNGs** before you commit.
  - Record with `./gradlew :feature:memory:recordRoborazziDebug`.
  - In `:app`, add `--tests '*LockScreenScreenshotTest*'` so only that test runs.
- **The baselines were recorded on Linux (a cloud container).** Your Mac may render text slightly
  differently (fonts are bundled, but the native graphics backend differs). So when
  `verifyRoborazziDebug` fails on screens you didn't touch, it is probably a rendering difference, not a
  regression. Open `<module>/build/outputs/roborazzi/*_compare.png` to check. Then re-record only the
  modules you changed. Don't re-record every module from the Mac, or the next Linux run will flag them
  all.
- Baselines that fail already, for reasons unrelated to rendering:
  - `life` timeline and trajectory use today's date.
  - `today` busy: the waiting-for-reply carousel renders differently.

  Re-record a baseline when you deliberately change that screen.
- New screens need a screenshot test. Copy `feature/memory/src/test/.../MemoryHubScreenshotTest.kt`: it
  wraps the content in `ZuriTheme` + `TownBackground`, uses invented names, and covers dark and light.

## Working on the Mac
- **JDK 21.** Either use Android Studio's bundled runtime:
  `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`
  or install one with `brew install --cask temurin@21` and use `/usr/libexec/java_home -v 21`.
- **Android SDK.** It's usually at `~/Library/Android/sdk`. Put `sdk.dir=/Users/<you>/Library/Android/sdk`
  in `apps/android/local.properties` (gitignored, never commit it). Accept licences with
  `$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses` so Gradle can fetch platform 37.2 itself.
- **One Gradle build at a time.** `gradle.properties` is tuned for 8 GB. Close Android Studio's own
  Gradle sync before a long CLI build.
- **The phone.**
  - Install and launch: `./gradlew :app:assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk`, then `adb shell am start -n app.zuri.android/.MainActivity`.
  - Never run `connectedAndroidTest`: it uninstalls the app and deletes the owner's data and model (see `README.md`).
  - Never `adb uninstall` or clear app data without asking.
- **Real data stays on the phone.** Screenshots, logcat and database dumps from the owner's phone
  contain real messages. Don't commit them, paste them into docs or tests, or upload them anywhere. Use
  invented names in fixtures.
- **Cloud-only workarounds don't apply here.** Cloud sessions need a Maven Central mirror init script,
  have to unset `JAVA_TOOL_OPTIONS`, and need extra proxy allow-lists. None of that is needed on a Mac.
  If you see it in a cloud session's notes, ignore it.
- **CI.** GitHub Actions currently fails to start any job (an account or billing issue), so CI won't
  catch anything. Run the tests and screenshot checks locally before you push.

## Verify before pushing
```bash
cd apps/android
./gradlew :app:assembleDebug                      # everything compiles
./gradlew :<module>:recordRoborazziDebug          # for each module whose screens you changed; then look at the PNGs
./gradlew :arch-tests:test                        # module boundaries, no networking, no raw Log
```
