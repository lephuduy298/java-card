ALTER TABLE top_up_intents ADD COLUMN write_started BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE travel_intents ADD COLUMN write_started BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE card_operations ADD COLUMN write_started BOOLEAN NOT NULL DEFAULT FALSE;
-- Existing authorized/uncertain work may already have reached a card. Never expire it by age.
UPDATE top_up_intents SET write_started=TRUE WHERE status<>'PENDING' OR authorization_body IS NOT NULL;
UPDATE travel_intents SET write_started=TRUE WHERE status<>'PENDING' OR authorization_body IS NOT NULL;
UPDATE card_operations SET write_started=TRUE WHERE status<>'PENDING' OR authorization_body IS NOT NULL OR terminal_id IS NOT NULL;
CREATE TABLE discarded_card_attempts (
 kind VARCHAR(16) NOT NULL,
 request_id CHAR(36) NOT NULL,
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
 discarded_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 PRIMARY KEY(kind,request_id)
);
