-- Imports into Business Studio from a file (docs/STUDIO_DOCUMENTS_LINK_PLAN.md §4).
-- Each committed import remembers what it created and what it changed, so it
-- can be undone in one tap.
CREATE TABLE IF NOT EXISTS import_runs (
  id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  source_name  VARCHAR(255),
  status       VARCHAR(12) NOT NULL DEFAULT 'committed',  -- committed | undone
  summary      JSONB NOT NULL DEFAULT '{}'::jsonb,         -- counts per kind
  created_rows JSONB NOT NULL DEFAULT '[]'::jsonb,         -- [{table, id}]
  updated_rows JSONB NOT NULL DEFAULT '[]'::jsonb,         -- [{table, id, before: {col: value}}]
  errors       JSONB NOT NULL DEFAULT '[]'::jsonb,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  undone_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS idx_import_runs_user ON import_runs (user_id, created_at DESC);
