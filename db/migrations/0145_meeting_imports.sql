-- Meetings handed over from MeetingMind (docs/MEETING_HANDOFF.md).
CREATE TABLE IF NOT EXISTS meeting_imports (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  source_app   VARCHAR(80) NOT NULL,           -- the sending app's package
  external_id  VARCHAR(128) NOT NULL,          -- the meeting's id in that app
  title        VARCHAR(300) NOT NULL,
  meeting_type VARCHAR(40),
  started_at   TIMESTAMPTZ NOT NULL,
  ended_at     TIMESTAMPTZ,
  summary      TEXT,
  payload      JSONB NOT NULL,                 -- the handoff as received
  event_id     UUID REFERENCES events(id) ON DELETE SET NULL,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, source_app, external_id)
);
CREATE INDEX IF NOT EXISTS idx_meeting_imports_user ON meeting_imports (user_id, started_at DESC);

CREATE TABLE IF NOT EXISTS meeting_import_attendees (
  meeting_id UUID NOT NULL REFERENCES meeting_imports(id) ON DELETE CASCADE,
  position   INT NOT NULL,
  name       VARCHAR(200) NOT NULL,
  contact_id UUID REFERENCES contacts(id) ON DELETE SET NULL,
  is_me      BOOLEAN NOT NULL DEFAULT FALSE,
  PRIMARY KEY (meeting_id, position)
);
CREATE INDEX IF NOT EXISTS idx_meeting_attendees_contact ON meeting_import_attendees (contact_id) WHERE contact_id IS NOT NULL;

-- Memory items that came from a meeting point back at it.
ALTER TABLE memory_items ADD COLUMN IF NOT EXISTS meeting_id UUID REFERENCES meeting_imports(id) ON DELETE SET NULL;
