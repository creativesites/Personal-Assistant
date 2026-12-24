# Zuri Town

A small 3D town, built in Godot 4, inside the native Android app. Each person you talk to has a
house. You walk around, see who is at the door, and reply from their porch. The aim is that keeping
up with people feels warm and a bit playful, never like an inbox or a telling-off.

Open it from **Today → Your town → Walk in**.

## Moving around

| Do this | And |
|---|---|
| Drag anywhere | A stick appears under your thumb and you walk; push further to run |
| Tap the ground | You stroll there |
| The arrows button, or a second finger | Hop |
| The map button | The whole town from above; drag to look around, pinch to zoom |
| Walk into a gold star | Picks it up. Twenty are hidden; nothing is saved, timed or lost |
| Tap the goat | It follows you |

While walking, the camera follows you low enough to see the sea, the far islands and the sky. Signs
show only for places nearby and for people who are waiting.

## What you see

| In the town | Means |
|---|---|
| A house, its roof in that person's colour | A person (groups have no house; at most 7 houses) |
| More floors | A closer tie |
| Lit windows and waving | They are waiting for a reply |
| Zzz and a drooping garden | It has been quiet. Never a penalty |
| Today's doors (up to 3) | The people worth visiting today. All visited: a festival |
| A courier on a bicycle, then "Sent!" | Your reply was handed to the messaging app. Not "delivered" |
| A flower in your garden | One per person looked after. Flowers never wilt |

## Places

Four places lead back into the app. Tap the building or its sign. A sign gives way to a neighbour's
sign when both want the same spot, so tap the building if you don't see one.

| Place | Opens |
|---|---|
| Post office | Chats |
| Market stall | Business studio |
| Library | Memory |
| Noticeboard | Nudges |

The town sends only the place's name, the app accepts only those four, and the town then closes. The
destination sits behind the same app lock as everything else.

## Rules

- **Nothing is sent without your tap**, and only the text you tapped or typed. The town never calls
  the auto-reply path.
- A failed or impossible send says so and celebrates nothing.
- Visiting someone asks for drafts straight away: from Zuri's cloud if that chat is linked and AI is
  on for it, otherwise on the phone.
- No streaks, timers or losses.
- The game scripts have no networking (checked by `:arch-tests`).
- Examples, tests and the preview use invented people only.

## How it fits together

```
:town process                                main app process
TownActivity (GodotActivity)  ── Messenger ──  TownBridgeService (not exported)
  ├ Godot game (GDScript, assets)                 ├ app lock check
  └ ZuriTownPlugin ("ZuriTown")                   └ TownSession → domain interfaces
                                                       └ TownDirector (who gets a house, today's doors)
```

- Godot can start only once per process and ends its process when it closes, so the town has its own.
- The bridge serves nothing until onboarding is done and Zuri is unlocked. Going to the town does not
  count as leaving Zuri; leaving from the town starts the lock timer (`AppLockController`).
- Screenshots are blocked in the town when they are blocked in the app, and it has no recents preview.
- `TownMemory` keeps today's doors and the garden count: conversation ids and times, no message text.
- Without a bridge service (the preview app, desktop) the game plays `sample_town.gd`.

## Working on it

The Godot project is `apps/android/feature/town/src/main/godot/`. It is copied into the APK as-is, so
building the app needs no Godot editor. To open or run it on a desktop, use Godot 4.8.

```bash
cd apps/android
./gradlew :townpreview:assembleDebug          # the town alone, sample people, installs beside Zuri
GODOT=/path/to/Godot feature/town/tools/run.sh   # 35 checks driven by real touches on desktop
./gradlew :feature:town:testDebugUnitTest :arch-tests:test
```

Things that bite:

- **No import step**, so don't use `class_name`, and load assets in code.
- **Declare every config change** on `TownActivity`. A recreation ends the process and the town vanishes.
- **Pad synthesised audio** past its loop point, or the mixer can read off the buffer and crash.
- **One light.** The light limits in `project.godot` keep the shader small.
- The Godot library also declares a FileProvider; the app manifest's `tools:replace` keeps Zuri's.

## Cost and limits

- The Godot engine adds about 65 MB to the installed app (arm64, debug build: 123 MB to 191 MB).
- The business side of the town is one market stall that opens the Studio, not a street of its own.
- Music and effects are synthesised on the device; fonts are Bricolage Grotesque and Plus Jakarta
  Sans under the OFL (licences beside the files).

## Business Bay

A second island over the bridge to the east is Business Studio as a place. Eight buildings (Customers,
Leads, Deals, Projects, Catalog, Suppliers, Documents, Money) show live counts on their signs, and what
stands outside follows them: crates (red when stock is low), coin stacks for money in and owed, paper for
unpaid invoices, flags for open deals. Walk up to one and Pip reads it out and offers to open that screen.
Studio's **Walk in** button starts you there.

The figures come from `BusinessTown` (app process): counts and totals only, no names. A part that
couldn't be read is left out rather than shown as zero.

## Life Hills and Memory Grove

Two more islands, built the same way (`world/district.gd`; each island file holds only what is its own).

| Island | Where | Buildings | Screen's **Walk in** button |
|---|---|---|---|
| Life Hills | West | Goals (a flag per goal, climbing with progress), Calendar, Story path, Notes | Goals |
| Memory Grove | North | Memory tree (a lantern per memory, red for promises owed), People, Nudges, Notices, Wishing well (Ask) | Memory |

The figures come from `LifeTown` (app process): counts and percentages only, never titles, names or words.
