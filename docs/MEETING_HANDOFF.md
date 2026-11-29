# Meeting handoff: MeetingMind → Zuri

MeetingMind can hand a finished meeting to another app on the same phone. Zuri is the first app that receives it. The format is generic on purpose:
- MeetingMind holds no Zuri-specific code;
- any app can receive it;
- nothing leaves MeetingMind unless the person sends it.

## Transport (Android, on the device)

Two apps are involved: the **sender** (MeetingMind) and the **receiver** (Zuri, or any other app).

1. **The sender writes the JSON** below to a file in its cache. It shares that file through its `FileProvider`, with a read grant.
2. **The sender fires an intent:**
   ```
   Intent.ACTION_SEND
   type        = application/vnd.meetingmind.meeting+json
   EXTRA_STREAM = content://<provider>/…/meeting-<id>.json   (FLAG_GRANT_READ_URI_PERMISSION)
   EXTRA_TEXT   = the human-readable summary (so plain-text apps still get something useful)
   EXTRA_SUBJECT = the meeting title
   ```
3. **The receiver** declares an `ACTION_SEND` intent filter for `application/vnd.meetingmind.meeting+json`. It reads the stream and validates `schema`.
4. **Auto-send (optional).** On Android 14+ the sender opts in to sharing its identity (`BroadcastOptions.setShareIdentityEnabled(true)`), so the receiver can check `getSentFromPackage()` and accept automatic broadcasts only from the sending app it expects.
    After the person picks a target app once, the sender can fire the same intent with `setPackage(<that app>)` when a meeting finishes processing. The sender turns this on with a setting; it is off by default.

Large meetings use a file (`EXTRA_STREAM`), never an intent extra, to stay clear of Binder size limits.

## Payload: `meetingmind.meeting.v1`

```json
{
  "schema": "meetingmind.meeting.v1",
  "app": { "package": "com.craftflowtechnologies.meetingmind", "versionName": "1.1" },
  "meeting": {
    "id": "the sender's stable meeting id",
    "title": "Pricing call with Chanda",
    "type": "meeting | lecture | interview | sermon | voice_memo | …",
    "startedAt": "2026-12-02T09:00:00+02:00",
    "endedAt": "2026-12-02T09:40:00+02:00",
    "language": "en",
    "attendees": [
      { "name": "Winston", "isMe": true },
      { "name": "Chanda Mwale", "email": null, "phone": "+260…", "isMe": false }
    ],
    "summary": "Markdown summary",
    "decisions": [ { "text": "Go with the annual plan", "evidence": "quote from the transcript" } ],
    "actionItems": [
      { "id": "a1", "text": "Send the revised quote", "owner": { "name": "Winston", "isMe": true },
        "dueAt": "2026-12-05T00:00:00+02:00", "dueText": "by Friday", "done": false, "evidence": "I'll send it by Friday" }
    ],
    "keyQuotes": [ { "speaker": "Chanda Mwale", "text": "…", "atSec": 312 } ],
    "transcript": null
  },
  "options": { "draftRecap": false }
}
```

**Field rules**

- **Required fields:** `schema`, `app.package`, `meeting.id`, `meeting.title` and `meeting.startedAt`. All others are optional.
- **`meeting.id`:**
  - It must be stable, because re-sending the same meeting updates it rather than duplicating it.
  - On a re-send, the receiver adds new action items and decisions, and keeps the ones it already has.
- **People:**
  - `isMe` marks the person using the phone.
  - `phone` or `email` make matching exact; otherwise the receiver matches on the name.
- **Times:** ISO-8601 with an offset. For a due date with no time, use `T00:00:00` local.
- **`transcript`:** `[{ speaker, text, startSec }]`, or `null`. It's included only when the person turns on "include transcript" in the sender. The default is off.
- **Limits:**
  - 50 attendees, 100 action items, 50 decisions, 30 quotes;
  - a whole payload of 8 MB.

## What Zuri does with it

`POST /api/meetings/import` takes the payload above.

**Processing**

1. **Attendees → contacts.** Matching tries phone, then email, then name.
   - Unmatched attendees come back with `candidates`.
   - The owner picks one with `PUT /api/meetings/:id/attendees/:position { contactId }`.
2. **Calendar.** The meeting becomes a Zuri calendar event (`events`, type `meeting`), linked to the first matched attendee.
3. **Action items → memory items** (`origin: meetingmind`, `review: suggested`, so they appear in the swipe deck):
   - owned by the owner → `my_promise` (or a `task` when no other attendee is known);
   - owned by a matched attendee → `their_promise`, linked to that person;
   - no owner → `task`;
   - `done: true` → `status: done`.
4. **Decisions** become `note` items on the meeting.
5. **Warmth.** A meeting counts as contact with every matched attendee in Networking warmth.
6. **Recap.** With `options.draftRecap`, Zuri drafts a recap message in the owner's voice for the first matched attendee. It's stored as a task with `followupDraft`.

**Limits:** at most 40 new meetings and 15 recap drafts per account per day.
- A new meeting over the limit returns **429 `daily_import_limit`**.
- Re-sending a known meeting is never limited.
- Over the recap limit, the import still succeeds without a recap.
- Imported items are always `suggested` until the owner confirms them.

**Response:** `{ meetingId, eventId, created, attendees: [{ position, name, isMe, contactId, candidates }], items, recap? }`. It returns 201 for a new meeting and 200 for an update.

**Reading meetings back**

- `GET /api/meetings?contactId=` lists imported meetings.
- `GET /api/meetings/:id` returns one meeting with its attendees and its memory items.
