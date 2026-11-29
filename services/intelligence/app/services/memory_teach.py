"""Teach Zuri: turn something the owner types or says into memory items.

"Mwila is allergic to peanuts" -> a fact about Mwila.
"Remind me to call Dad on Sunday at 6" -> a task with a due time.
"Chanda owes me the deck by Friday" -> their promise, due Friday.

Only parsing happens here. The API matches person names to contacts and
stores the items (services/api/src/routes/memory-hub.ts).
"""
from __future__ import annotations

import json
from datetime import datetime
from zoneinfo import ZoneInfo

from ..ai.claude import extract_json_text
from ..ai.router import complete_routed

KINDS = ('my_promise', 'their_promise', 'request_to_me', 'event', 'fact', 'task', 'note')

SYSTEM = """You file what the owner tells you into their personal memory.
Return JSON only: {"items": [ ... ]}. Each item:
  "kind": one of my_promise (the owner will do something for someone), their_promise (someone will do something for the owner),
          request_to_me (someone asked the owner for something), event (a meeting/occasion at a time), fact (a lasting fact
          about a person or the owner), task (a to-do for the owner with no other person owed), note (anything else worth keeping),
  "text": one short, clear sentence in the owner's terms (e.g. "Call Dad", "Mwila is allergic to peanuts"),
  "personName": the other person's name exactly as written, or null (null for facts about the owner themself),
  "dueAt": ISO-8601 with offset in the owner's time zone, or null,
  "dueHasTime": true only if a clock time was given,
  "remindAt": ISO-8601 when the owner asked to be reminded at a specific time, else null.
Rules: never invent people, dates or details. Relative dates ("Sunday", "tomorrow", "next week Friday") resolve against
NOW below; a bare weekday means the next one. With no time given, use 09:00 for dueAt and set dueHasTime false.
Split clearly separate things into separate items; keep one thing as one item. If nothing is worth keeping, return {"items": []}."""


async def parse_teach(user_id: str, text: str, tz: str = 'Africa/Lusaka') -> dict:
    try:
        zone = ZoneInfo(tz)
    except Exception:
        zone = ZoneInfo('Africa/Lusaka')
    now = datetime.now(zone)
    user = f"NOW: {now.strftime('%A %Y-%m-%d %H:%M %z')} ({tz})\n\nOwner says:\n{text.strip()[:2000]}"
    res = await complete_routed(
        'memory', [{'role': 'system', 'content': SYSTEM}, {'role': 'user', 'content': user}],
        user_id=user_id, json_mode=True, max_tokens=1200, timeout_sec=60,
    )
    try:
        data = json.loads(extract_json_text(res.text))
    except Exception:
        return {'items': [], 'model': res.model, 'error': 'unparseable'}
    items = []
    for it in (data.get('items') or [])[:10]:
        kind = it.get('kind')
        body = (it.get('text') or '').strip()
        if kind not in KINDS or not body:
            continue
        items.append({
            'kind': kind,
            'text': body[:500],
            'personName': (it.get('personName') or None),
            'dueAt': it.get('dueAt') or None,
            'dueHasTime': bool(it.get('dueHasTime')),
            'remindAt': it.get('remindAt') or None,
        })
    return {'items': items, 'model': res.model}
