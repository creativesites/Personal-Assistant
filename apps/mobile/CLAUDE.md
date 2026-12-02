# apps/mobile — agent guide

The Zuri mobile app (Expo 51 / React Native 0.74) uses the **Zuri Universe** design system: a dark, animated star system where the user is the sun and contacts are planets. **Read `docs/MOBILE_UNIVERSE_DESIGN.md` before changing any screen.** It is the source of truth for tokens, screen specs, data mapping and motion.

## Setup
- Not part of the root npm workspace (React 18/19 conflict). Run `npm install --legacy-peer-deps` **inside `apps/mobile`**.
- `EXPO_PUBLIC_API_URL` points the app at the API (defaults to `http://localhost:3000`).

## Verify every change
```bash
cd apps/mobile
npx tsc --noEmit                                    # must be clean
npx expo export --platform android --output-dir /tmp/zuri-export   # Metro + Hermes bundle must succeed
```

## Building an APK
CI builds it, not this container (cloud sandboxes usually can't reach Google's Android SDK host). `.github/workflows/mobile-apk.yml` runs on every push to `main` that touches `apps/mobile/**`, or on demand from the Actions tab ("Mobile APK" → Run workflow, with an optional API URL). It runs `expo prebuild` → `gradlew assembleRelease` and uploads `zuri-universe-<run>.apk` as a run artifact, kept for 30 days.
- `versionCode` = the run number, so each new APK installs as an update over the last one.
- It's signed with the debug keystore. That's fine for sideloading, but the Play Store needs a real keystore.
- The package is `com.zuri.app`. The native Kotlin app (`apps/android`) is `app.zuri.android`, so both can be installed side by side.
- `EXPO_PUBLIC_API_URL` is inlined at build time, and defaults to production `https://34-13-48-134.sslip.io`.
- `android/` is generated and gitignored. Never commit it.

**Building in a cloud session (works, if CI is down):** the environment must allow `dl.google.com`, `www.jitpack.io` and `repo.reactnative.dev` (Maven Central redirects the `react-android`/`hermes-android` AARs there). You also need a Java 17 JDK (`apt-get install -y openjdk-17-jdk-headless`). The sandbox's `JAVA_TOOL_OPTIONS`/`_JAVA_OPTIONS` make every JVM print "Picked up ..." on stderr, and AGP treats any stderr from the prefab tool as `CXX1210 No compatible library found`. So run gradle with both vars unset (`env -u JAVA_TOOL_OPTIONS -u _JAVA_OPTIONS`), and put the proxy/truststore settings in `~/.gradle/gradle.properties` as `systemProp.*` + `org.gradle.jvmargs` instead. Then run `npx expo prebuild --platform android --no-install` and `cd android && ./gradlew :app:assembleRelease --no-daemon`. Expect about 17 minutes. Maven Central may return 429 on the first run, so retry.

## Working on the Mac
The owner's Mac is the easiest place to run this app on a real phone or emulator.
- **Node and JDK.**
  - Use Node 20, the version CI uses: `brew install node@20`, or nvm.
  - React Native 0.74's Gradle plugin needs **JDK 17**, not 21: `brew install --cask zulu@17`, then `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`.
  - The native app in `apps/android` wants 21, so set `JAVA_HOME` per terminal.
- **Android SDK** from Android Studio: `export ANDROID_HOME=~/Library/Android/sdk` and add
  `$ANDROID_HOME/platform-tools` to `PATH` for `adb`.
- **Run on the phone or emulator** (dev client, hot reload): `npx expo run:android`. To point the app at
  the API on your Mac, set `EXPO_PUBLIC_API_URL=http://<your-mac-LAN-IP>:3000`. `localhost` means the
  phone itself.
- **Release APK.** Run `npx expo prebuild --platform android --no-install`, then
  `cd android && ./gradlew :app:assembleRelease`. The APK lands in `android/app/build/outputs/apk/release/`.
  The cloud-only workarounds above (env vars, proxy, init scripts) are not needed on a Mac.
- **Two apps on one phone.** This app (`com.zuri.app`) installs alongside the native app
  (`app.zuri.android`). Don't uninstall or clear data for either without asking the owner: the native
  app's data lives only on the phone.
- **iOS** is not set up (no iOS build has been made). Don't add `ios/` to git.
- **Keep it out of git.** `android/`, `ios/` and `.expo/` are generated. Phone screenshots and logs show
  real conversations.

## Layout
```
src/
  universe/        design-system kit — import everything from '../universe'
    theme.ts       colours, gradients, fonts, radii, planet skins, health bands, helpers
    motion.tsx     MotionProvider, useLoop, useEntrance (speed setting + Reduce Motion)
    Starfield.tsx  SpaceScreen (every screen's root) + animated sky
    Orb.tsx        lit sphere — planets, sun, core
    OrbitSystem.tsx  2.5D tilted orbits (native-driver projection, occlusion, tap targets)
    Glass.tsx, Rise.tsx, Kit.tsx, Icons.tsx, Dock.tsx, ControlDeck.tsx,
    HoloDeck.tsx, WarpTunnel.tsx, PlanetHero.tsx
  screens/         one file per screen (Login=Ignition, Inbox=Signals, Conversation=Signal Tunnel,
                   Relationships=Orbits, Proactive=Missions)
  navigation/      stack + tabs; custom tab bar is universe/Dock
  lib/api.ts       typed client — shapes mirror services/api exactly
```

## Rules
1. Wrap every screen in `<SpaceScreen>`. No light backgrounds, no light mode.
2. Use tokens from `theme.ts` and fonts from `fonts.*`. Don't hardcode a hex that has a token, and don't add font weights without adding them to `App.tsx`'s `useFonts` (each `.ttf` is required individually to keep the bundle small).
3. All animation goes through `useLoop` / `useEntrance` / springs with `useNativeDriver: true`. Never animate layout props. That's what makes the motion setting and OS Reduce Motion work.
4. Every visual variable encodes real data (distance = health, size = tier, pulse = unread). Record new mappings in the design doc's §7.
5. Interactive elements: `Pressable` with `accessibilityRole` + label, ≥ 44 px target, haptics via `tap()`.
6. Nothing sends without an explicit user tap. AI drafts stay editable.
7. Icons are stroke SVGs in `universe/Icons.tsx`. No emoji, no icon fonts.
8. Keep files under ~500 lines; new shared visuals go in `src/universe/` and get exported from `index.ts`.
9. Check API response shapes against `services/api/src/routes/*` (or `docs/mobile/BACKEND_API_MAP.md`) before adding a call. The original scaffold guessed wrong.
10. Update `docs/MOBILE_UNIVERSE_DESIGN.md` in the same change as any design change.

## Context
- `docs/mobile/` holds a separate, pending proposal (D-01) to replace this app with native Kotlin/Compose. Until that's approved, this app is live work. If it's approved, the Universe design language carries over (design doc §11).
- Launch assets live in `assets/` (icon, Android adaptive icon, splash). See design doc §3.1b before replacing them.
- Auth is still email/password (`/api/auth/login`), which doesn't work for Clerk-only accounts. This is a known gap.
