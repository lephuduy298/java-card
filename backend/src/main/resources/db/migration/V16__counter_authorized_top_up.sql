ALTER TABLE card_issuances ADD COLUMN credit_key_version SMALLINT NOT NULL DEFAULT 0,
 ADD COLUMN credit_key_envelope VARBINARY(256) NULL;
ALTER TABLE top_up_intents ADD COLUMN authorization_mode VARCHAR(16) NOT NULL DEFAULT 'PIN',
 ADD COLUMN authorization_body VARBINARY(80) NULL,
 ADD COLUMN card_proof VARBINARY(127) NULL;
