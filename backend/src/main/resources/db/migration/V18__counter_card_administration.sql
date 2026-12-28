ALTER TABLE card_operations
 ADD COLUMN authorization_mode VARCHAR(12) NOT NULL DEFAULT 'PIN',
 ADD COLUMN authorization_body VARBINARY(106),
 ADD COLUMN card_proof VARBINARY(127),
 ADD CONSTRAINT ck_card_operation_authority CHECK(authorization_mode IN ('PIN','COUNTER'));
