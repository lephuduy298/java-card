ALTER TABLE card_issuances MODIFY terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL;
ALTER TABLE card_issuances ADD request_source VARCHAR(12) NOT NULL DEFAULT 'TERMINAL',
 ADD photo_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD photo_operation_id CHAR(36) NULL;
CREATE TABLE issuance_request_photos (
 issuance_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 content VARBINARY(2048) NOT NULL,
 FOREIGN KEY(issuance_id) REFERENCES card_issuances(id)
);
CREATE TABLE operation_request_photos (
 operation_id CHAR(36) PRIMARY KEY,
 content VARBINARY(2048) NOT NULL,
 FOREIGN KEY(operation_id) REFERENCES card_operations(id)
);
