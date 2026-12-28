ALTER TABLE travel_intents
 ADD COLUMN authorization_mode VARCHAR(12) NOT NULL DEFAULT 'PIN',
 ADD COLUMN authorization_body VARBINARY(106),
 ADD COLUMN card_proof VARBINARY(173),
 ADD CONSTRAINT ck_travel_authority CHECK(authorization_mode IN ('PIN','COUNTER'));
