ALTER TABLE record_kb_record
  ADD COLUMN index_generation BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN index_retries INTEGER NOT NULL DEFAULT 0 CHECK (index_retries BETWEEN 0 AND 3),
  ADD COLUMN index_progress_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now();

-- Let the first scan take over unfinished work created before recovery counters existed.
UPDATE record_kb_record SET index_progress_at = TIMESTAMPTZ 'epoch'
WHERE index_status IN ('PENDING', 'PROCESSING');

DROP INDEX record_kb_unindexed;
CREATE INDEX record_kb_record_recovery ON record_kb_record (index_status, index_progress_at, id)
  WHERE index_status IN ('PENDING', 'PROCESSING');
