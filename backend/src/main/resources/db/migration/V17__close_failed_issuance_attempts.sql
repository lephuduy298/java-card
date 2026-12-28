ALTER TABLE card_issuances DROP CHECK ck_issuance_status;
ALTER TABLE card_issuances ADD CONSTRAINT ck_issuance_status
 CHECK(status IN ('ISSUING','UNKNOWN','CONFIRMED','FAILED'));
