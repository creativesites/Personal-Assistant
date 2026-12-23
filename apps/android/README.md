# Zuri Android

Native Kotlin / Jetpack Compose app. Local-first: it is fully usable without a Zuri account, and the
phone owns the data it creates. Design and plan: `docs/mobile/` (start with `IMPLEMENTATION_PLAN.md`).
Prototype: `design/mobile/index.html`.

## Status: M1 done; M2 built and running on the reference S20; M3 local AI runtime built; M4 built; M5 (workspaces and context isolation) built

| Area | State |
|---|---|
| Modules, version catalog, CI (path-filtered) | done |
| Design system: light and dark themes, workspace context tints, Manrope typography, components | done |
| Encrypted database: Room + SQLCipher; key wrapped by Android Keystore (StrongBox when available) | done |
| Secrets: Tink AEAD with a Keystore master key (replaces deprecated security-crypto) | done |
| App lock: biometric or device credential, timeouts; screenshot blocking; blank recents preview | done |
| Backups: disabled; every data domain excluded from cloud backup and device transfer | done |
| Onboarding (Welcome, Privacy, local start), Today (first-day state), Settings (theme), Security, Privacy Center (measured values) | done |
| Workspaces: Personal plus business workspaces, context switcher, tinted chrome | done; isolation enforced in M5 |
| Network | **none**: the app has no INTERNET permission in M1, enforced by a test |
| **M2** Notification listener; per-source opt-in (all off by default); capture gate checked before a notification is read | built |
| **M2** Source adapters (WhatsApp, WA Business, Telegram, Signal, Messenger, Slack, Gmail, Google/Samsung Messages), normaliser with honest placeholders (media, deleted, one-time-code hidden, preview hidden) | built; synthetic golden fixtures until the M0 spike |
| **M2** Ingest: dedup by fingerprint, edits with history, sender deletions (text dropped), exclusions, store-only, retention (raw 7 days; per-source message retention) | built |
| **M2** Sources screen with the prominent disclosure, listener health, restricted-settings and battery guidance; Inbox; read-only conversation with provenance; selective deletion | built |
| Network | `INTERNET` only for model downloads, in `:core-ai:remote`; every attempt is in the egress ledger ("What leaves my phone") |
| **M3** Model catalog (Gemma 4 E2B/E4B, Granite 4.0 350M, EmbeddingGemma), verified resumable downloads, fit verdicts, AI tier, benchmark with a structured-output check | built; Gemma 4 E2B verified on the S20 |
| **M3** LiteRT-LM in its own `:llm` process: an engine crash or memory kill fails the call, not the app; the process ends after 90 s idle | built, crash test passed on the S20 |
| **M3** PrivacyGate (default deny; SECRET never leaves); remote AI calls need a GateToken (Konsist rule) | built; no remote provider exists |
| **M4** Perception: hourly batches of 12 messages per chat (last 30 days, groups excluded), schema-constrained JSON from the model, grounding (real message, real quote, kind fits speaker), date resolution; rules-only Essential tier | built |
| **M4** Memory screen (promises, owed to you, events, about people, done; confirm/edit/not right/delete; source link); Today shows open promises and the week's events | built |
| **M4** Ask Zuri: name-scoped hybrid retrieval (understood items + full-text search), answers cite sources or say not found | built |
| **M4** Reply from Zuri through the live WhatsApp notification (user taps send); WhatsApp's echo deduplicated | built, verified on the S20 |
| **M4** Model extraction eval on the S20: fixtures and 10 held-out chats each pass commitments P ≥ 0.85, R ≥ 0.70 | passed |
| **M4** Reply drafts in the owner's voice (whole chat, open items, facts, voice profile), copy on demand; per-chat auto-replies with hold rules and limits (D-22) | built; drafts verified on the S20, auto-replies awaiting the owner's test |
| **M4** Chat state (port of the server's conversation memory: whose turn, open questions, agreements), mood without a model, on-demand summary; Today "Waiting for your reply" | built |
| **M4** Learning loop: turned-down drafts not offered again in that chat for 14 days; rejected memories not suggested again | built |
| **M4** Meaning-based search: EmbeddingGemma 2 (270M) in the `:llm` process, message vectors (v7), fused with keyword search in Ask Zuri | built; not yet run on the S20 |
| **M5** Scope enforced in the DAOs (workspace filter before ranking) and checked again before any prompt (`ContextScope.requireAll`); reply drafts and summaries use only their chat's workspace | built |
| **M5** Workspace rules (an app's new chats go to a business), move a chat with everything derived from it, delete a business workspace | built |
| **M5** Hybrid view (Personal plus chosen businesses, slate tint, workspace label on each chat); Ask's "Also look in Personal"; context ledger in Privacy Center | built |
| **M5** Business navigation (Today, Inbox, Studio, Ask, Documents), workspace settings, local brand profile | built (Studio and Documents are shells until M10/M11) |
| **M5** Isolation tests: randomised three-workspace property test over Ask prompts and sources (150 cases), 10 red-team questions, drafter and summary isolation | passing |
| **Zuri Town** 3D town (Godot 4) opened from Today: visit people, reply from their porch (see [docs/ZURI_TOWN.md](../../docs/ZURI_TOWN.md)) | built; not yet run on a phone |

## Build

Requirements: JDK 17+ (21 recommended), Android SDK. The build downloads platform 37.2 itself if licences are accepted. Create `local.properties` with `sdk.dir=…`.

```bash
cd apps/android
./gradlew :app:assembleDebug                 # APK in app/build/outputs/apk/debug
./gradlew :domain:test :core:common:testDebugUnitTest :core:security:testDebugUnitTest \
          :data:local:testDebugUnitTest :engine:ingest:testDebugUnitTest :engine:perception:testDebugUnitTest \
          :engine:retrieval:testDebugUnitTest :core-ai:testDebugUnitTest :core-ai:remote:testDebugUnitTest \
          :app:testDebugUnitTest :arch-tests:test
# On a phone with a model installed: the Standard-tier extraction eval (ZURI_EVAL lines in logcat).
# Use adb, not connectedAndroidTest: that task uninstalls the app afterwards, deleting its data and model.
./gradlew :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class app.zuri.android.ModelEvalTest app.zuri.android.test/androidx.test.runner.AndroidJUnitRunner
./gradlew recordRoborazziDebug               # re-record screenshot baselines (light and dark)
./gradlew verifyRoborazziDebug               # compare against src/test/screenshots
```

`gradle.properties` is tuned for an 8 GB machine (one 3 GB daemon, in-process Kotlin). Run one Gradle build at a time.

## Modules

| Module | Role |
|---|---|
| `:app` | Activity, navigation shell, app lock gate, DI root |
| `:domain` | Pure Kotlin models and repository interfaces (workspaces, context scope, settings) |
| `:core:common` | UUIDv7 ids, clock, redacting `ZuriLog` |
| `:core:ui` | Theme, tints, typography, components |
| `:core:security` | Keystore key wrapping, database key, Tink secret store, app lock |
| `:data:local` | Encrypted Room database, repositories, preferences, storage inspection |
| `:engine:ingest` | NotificationListenerService, snapshot extraction, source adapters, normaliser, dedup, retention |
| `:core-ai`, `:core-ai:remote` | Model catalog, install and verification, device profile, LiteRT-LM in the `:llm` process, benchmarks; the downloader (the only network code) |
| `:engine:perception` | Reads messages into promises, requests, events and facts: model extractor, rules, grounding, dates, the hourly worker, the labelled eval fixtures |
| `:engine:retrieval` | Ask Zuri: query planning, retrieval, cited answers |
| `:feature:onboarding`, `:feature:today`, `:feature:settings`, `:feature:sources`, `:feature:inbox`, `:feature:models`, `:feature:memory`, `:feature:ask` | Screens and view models |
| `:feature:town` | Zuri Town: the Godot game, its activity (`:town` process) and what it may show and send |
| `:townpreview` | The town alone with invented people, for trying it on a phone |
| `:arch-tests` | Konsist rules: module boundaries, no networking, no raw `android.util.Log` |

## Deviations from the plan

- SDK levels follow D-15: compileSdk 37.2 (current AndroidX/Compose require at least 37.1), targetSdk 36, minSdk 29.
- Business navigation shows Studio and Documents from M5, but both are shells until Business Studio (M10) and the Document Engine (M11).
- The identity `app.zuri.android` and the name "Zuri" are placeholders (Q-11).
- M2 ingest runs in-process (a conflated single consumer) instead of as WorkManager work: the bound listener keeps the process alive and the work needs no model. Rows left pending by a killed process are processed on the next start. Retention piggybacks on ingest at most every 12 hours.
- M2 has no generic adapter for arbitrary apps: listing every installed app needs `QUERY_ALL_PACKAGES`, which Play restricts. Only the nine supported apps are visible to Zuri (`<queries>`).
- M2 stores the sender's name and key on each message; the `person` table and identity resolution arrive with M4/M6.
- A new chat goes to Personal unless its app has a workspace rule; a chat the owner moved stays where it was moved.
- Ask retrieval is understood items plus keyword (FTS4) and meaning (EmbeddingGemma) matches, fused by reciprocal rank. Without the embedding model installed it falls back to keywords. Vectors are brute-force cosine over at most 6,000 recent messages per scope.
- Perception reads only the last 30 days and skips groups unless analysis is on for them; on the S20's CPU one 12-message batch takes about 20 s.
- Memory confidence is computed from grounding (quote length, agreement with the rules, a resolved date), not from the model's own score.

## What M2 still needs before it can be called done

The M2 acceptance criteria are measured on real phones, which this environment doesn't have:
- the M0 notification spike: real captures from each app (anonymised) to replace the synthetic fixtures, and to confirm whether WhatsApp's `shortcutId` is the chat JID;
- a 7-day dogfood: ≥ 99% of notifications from enabled sources stored exactly once, zero from other apps;
- the listener callback p95 under 5 ms, and the listener-rebind instrumented test.
