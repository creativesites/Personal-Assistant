# Memory API — the memory hub

Server contract for the phone's Memory page: see, correct and act on everything Zuri remembers.

- **Code:** `services/api/src/routes/memory-hub.ts`, `services/intelligence/app/services/memory_teach.py`.
- **Schema:** `db/migrations/0144_memory_hub.sql`.
- **Auth:** all endpoints take `Authorization: Bearer <Zuri JWT>`; device tokens work.

## Privacy: the cloud-sync toggle

What the phone extracts stays on the phone unless the owner switches cloud sync on.

- `GET /api/memory/settings` returns `{ cloudSync }`. It defaults to `false`.
- `PUT /api/memory/settings` takes `{ cloudSync: boolean, purge?: boolean }` and returns `{ cloudSync, purged }`.
  - Turning sync off with `purge: true` deletes every device-origin item from the server, and the lessons learned from them. Ask the owner whether to purge.
- While sync is off, `POST /api/memory/items:batch` and `GET /api/memory/lessons` return **403 `cloud_sync_off`**, and the change feed leaves out device-origin items.
- Things the owner adds on the server are always stored: Teach Zuri, manual tasks, and actions on server memories.

## Memory items

A memory item is a promise, request, event, fact, task or note.

`kind` is one of:
- `my_promise`, `their_promise`, `request_to_me`, `event`, `fact` (the phone's five kinds);
- `task`, `note`.

`origin` is one of:
- `device_model`, `device_rules`: from the phone;
- `user`: added by hand;
- `teach`: from Teach Zuri;
- `derived`: created by an action on a server memory.

The item shape:

```ts
{ id, origin, deviceId, kind, text, contactId, contactName, conversationId,
  sourceWaMessageId, sourceMessageId, sourceQuote, sourceSentAt, dueAt, dueText, dueHasTime, remindAt,
  confidence, status: 'open'|'done'|'dismissed', review: 'suggested'|'confirmed', pinned,
  eventId, eventStart, deviceCalendarRef, followupDraft: { messages: string[], model, createdAt } | null,
  derivedFrom: { source, id } | null, createdAt, updatedAt, deletedAt }
```

### Upload from the phone

`POST /api/memory/items:batch` takes `{ deviceId, items: [...], deleted: [ids] }` and returns `{ upserted, deleted }`. It works only while sync is on.

- Each item: `{ id (the phone's UUID), origin, kind, text, conversationId?, sourceWaMessageId?, sourceQuote?, sourceSentAt?, dueAt?, dueText?, dueHasTime, remindAt?, confidence?, status, review, pinned, deviceCalendarRef?, updatedAt }`.
- **Conflicts:** last write wins by `updatedAt`.
- **Contact:** `contactId` is derived from `conversationId`.

### Change feed

`GET /api/memory/items?cursor=&limit=200` returns `{ items, nextCursor, hasMore }`, ordered by `updatedAt`.

- Use it to pull what changed on the server: taught items, calendar moves, actions, and edits from the web.
- Deletions arrive as items with `deletedAt` set.
- An FCM tickle with reason `memory` tells the phone to pull.

### Add by hand

`POST /api/memory/items` takes `{ kind, text, contactId?, dueAt?, dueHasTime?, remindAt?, pinned? }` and returns 201 `{ item }`.

- The item is created as `confirmed`.
- Facts are pinned automatically.

## Unified feed: everything Zuri remembers

`GET /api/memory/feed?contactId=&source=&before=&limit=50` returns `{ memories, nextBefore, upcoming? }`.

- Each memory: `{ source, id, kind, text, contactId, contactName, confidence, createdAt, status, pinned, dueAt, review?, conversationId, messageId, waMessageId }`.
- `conversationId`, `messageId` (Zuri's id) and `waMessageId` point at the message the memory came from, for "Open chat at the message". They are null when unknown; insights don't record their source yet.
- `source` is one of:
  - `item`;
  - `insight`: AI observations about a contact;
  - `life_event`;
  - `business_fact`;
  - `advisor_memory`: what Ask Zuri learned about the owner.
- Business facts and advisor memories appear only when there's no `contactId`.
- With `contactId`, the response adds `upcoming`: that person's calendar events from yesterday onwards. This is the person view.

## Correct, forget, learn

- **`PATCH /api/memory/:source/:id`** edits a memory.
  - For an item, the body is any of `{ text, kind, status, review, pinned, contactId, dueAt, dueHasTime, remindAt, deviceCalendarRef }` and it returns `{ item }`.
  - For any other source, the body is `{ text, date? }` and it returns 204.
  - A text or kind change is logged as a lesson.
  - Changing `dueAt` moves the linked Zuri calendar event.
- **`DELETE /api/memory/:source/:id`** forgets a memory and returns 204. Items are soft-deleted; insights and facts are deactivated.
- **`POST /api/memory/feedback`** is what the swipe deck uses. It takes `{ source, itemId, action: confirm|reject|done|edit, reason?, kind?, originalText?, correctedText?, sourceQuote? }` and returns 204.
  - `reason` is one of `wrong_person`, `not_a_promise`, `joke`, `already_done`, `wrong_date`, `wrong_kind`, `other`.
  - Confirming an item sets `review=confirmed`; rejecting it dismisses it.
  - On server sources, confirming raises confidence; rejecting deactivates the memory.
- **`GET /api/memory/lessons?kind=&limit=40`** returns `{ lessons, accuracy }`. It needs sync on.
  - `lessons` are recent corrections: `{ kind, action, reason, originalText, correctedText, sourceQuote }`. Feed them to the phone's extractor as examples.
  - `accuracy` is per kind over 30 days: `{ kind, confirmed, rejected, edited, rate }`. This drives the accuracy meter.

## Actions: turn a memory into something done

`POST /api/memory/:source/:id/actions` takes `{ type, dueAt?, dueHasTime?, remindAt?, title?, durationMinutes? }` and returns `{ item }`.

On a server memory (an insight or a life event, for example), the action creates a linked item first (`origin: derived`). Calling the same action again reuses that item.

| type | Effect |
|---|---|
| `task` | Confirms the item as an open to-do with `dueAt` and `remindAt`. |
| `calendar` | Creates (or updates) a **Zuri calendar** event (`events` table, visible on the web calendar) and sets `eventId`. It needs a due time: 400 `due_required`. |
| `followup` | Drafts a nudge in the owner's voice through the reply engine and stores it as `followupDraft.messages`. It needs a contact: 400 `contact_required`. Send it with the normal send endpoint. |
| `pin` | Pins the item as a fact. The reply engine then uses it for that contact. |

### Calendar: both calendars, synced

1. **Zuri side.** The `calendar` action creates the Zuri event.
2. **Phone side.** The phone writes the same event to the phone's calendar (Google Calendar) and stores its id with `PATCH … { deviceCalendarRef }`.
3. **Phone calendar → Zuri.** When the phone's event moves, `PATCH … { dueAt }`. The server moves the Zuri event too.
4. **Zuri → phone calendar.** When the Zuri event moves (web calendar), a database trigger moves the item's `dueAt` and bumps `updatedAt`. The phone sees it in the change feed and updates its own calendar event.

## Teach Zuri

`POST /api/memory/teach` takes `{ text, tz? }`. The default `tz` is `Africa/Lusaka`. It returns `{ items, needsPerson, model }`.

- **What it does.** It parses free text or a voice transcript into items, for example:
  - "Mwila is allergic to peanuts" → a fact;
  - "Remind me to call Dad on Sunday at 6" → a task due Sunday 18:00.
- **What gets stored.** Items are stored `confirmed`; facts are pinned.
- **People.** Names are matched to contacts.
  - `needsPerson` lists `{ itemId, personName, candidates: [{ contactId, name }] }` when the match isn't unique or there isn't one. Ask the owner to pick, then `PATCH /api/memory/item/:itemId { contactId }`.
- **Model and speed.** It uses the `memory` routing job (Claude Sonnet first) and takes about 2–3 s.

## How memory makes replies better

Reply drafts for a contact now include:
- facts the owner **pinned** or **confirmed** about that person;
- promises and requests still **open** between them, with due dates, mentioned only if it fits naturally.

Suggested (unconfirmed) items are never used.
