ALTER TABLE record_kb_record ADD COLUMN index_attempt UUID;
CREATE TABLE record_kb_segment (
  record_id BIGINT NOT NULL REFERENCES record_kb_record(id) ON DELETE CASCADE,
  version BIGINT NOT NULL,
  kind VARCHAR(2) NOT NULL,
  ordinal INTEGER NOT NULL,
  embedding vector(1024) NOT NULL,
  CHECK ((kind = 'QA' AND ordinal = 0) OR (kind = 'QQ' AND ordinal > 0)),
  PRIMARY KEY (record_id, version, kind, ordinal)
);
CREATE INDEX record_kb_unindexed ON record_kb_record (id) WHERE index_status = 'PENDING';
