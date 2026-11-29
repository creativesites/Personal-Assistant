-- Memory hub (docs/MEMORY_API.md): one place to see, correct and act on
-- everything Zuri remembers, and to learn from the owner's corrections.

-- Device memories leave the phone only when the owner switches this on.
CREATE TABLE IF NOT EXISTS memory_settings (
  user_id    UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  cloud_sync BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Memory items: the phone's extracted items (when synced), plus tasks,
-- notes and facts the owner adds or derives here. Ids from the phone are kept.
CREATE TABLE IF NOT EXISTS memory_items (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  origin              VARCHAR(20) NOT NULL,      -- device_model | device_rules | user | teach | derived
  device_id           VARCHAR(128),
  kind                VARCHAR(20) NOT NULL,      -- my_promise | their_promise | request_to_me | event | fact | task | note
  text                TEXT NOT NULL,
  contact_id          UUID REFERENCES contacts(id) ON DELETE SET NULL,
  conversation_id     UUID REFERENCES conversations(id) ON DELETE SET NULL,
  source_wa_message_id VARCHAR(255),
  source_quote        TEXT,
  source_sent_at      TIMESTAMPTZ,
  due_at              TIMESTAMPTZ,
  due_text            VARCHAR(200),
  due_has_time        BOOLEAN NOT NULL DEFAULT FALSE,
  remind_at           TIMESTAMPTZ,
  confidence          REAL,
  status              VARCHAR(12) NOT NULL DEFAULT 'open',       -- open | done | dismissed
  review              VARCHAR(12) NOT NULL DEFAULT 'suggested',  -- suggested | confirmed
  pinned              BOOLEAN NOT NULL DEFAULT FALSE,            -- the reply engine uses pinned facts
  event_id            UUID REFERENCES events(id) ON DELETE SET NULL,  -- Zuri calendar
  device_calendar_ref VARCHAR(255),                               -- the phone's calendar event
  followup_draft      JSONB,                                      -- ready nudge messages
  derived_from_source VARCHAR(20),                                -- insight | life_event | business_fact | advisor_memory
  derived_from_id     UUID,
  created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  deleted_at          TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_memory_items_changes ON memory_items (user_id, updated_at, id);
CREATE INDEX IF NOT EXISTS idx_memory_items_contact ON memory_items (user_id, contact_id) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_memory_items_event ON memory_items (event_id) WHERE event_id IS NOT NULL;

-- Every confirm / reject / edit is a lesson for the extractors.
CREATE TABLE IF NOT EXISTS memory_feedback (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  source         VARCHAR(20) NOT NULL,   -- item | insight | life_event | business_fact | advisor_memory
  item_id        UUID NOT NULL,
  kind           VARCHAR(40),
  action         VARCHAR(12) NOT NULL,   -- confirm | reject | edit | done | forget
  reason         VARCHAR(30),            -- wrong_person | not_a_promise | joke | already_done | wrong_date | wrong_kind | other
  original_text  TEXT,
  corrected_text TEXT,
  source_quote   TEXT,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_memory_feedback_user ON memory_feedback (user_id, kind, created_at DESC);

-- A calendar edit (web, or the phone's calendar synced back) moves the
-- linked memory's due time and shows up in the memory change feed.
CREATE OR REPLACE FUNCTION memory_items_follow_event() RETURNS trigger AS $$
BEGIN
  UPDATE memory_items
     SET due_at = COALESCE(NEW.event_datetime, NEW.event_date::timestamptz, due_at),
         due_has_time = NEW.event_datetime IS NOT NULL,
         updated_at = NOW()
   WHERE event_id = NEW.id
     AND due_at IS DISTINCT FROM COALESCE(NEW.event_datetime, NEW.event_date::timestamptz, due_at);
  RETURN NEW;
END $$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_memory_items_follow_event ON events;
CREATE TRIGGER trg_memory_items_follow_event
  AFTER UPDATE OF event_datetime, event_date ON events
  FOR EACH ROW EXECUTE FUNCTION memory_items_follow_event();
