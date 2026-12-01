CREATE TABLE card_profiles (
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 revision INT NOT NULL DEFAULT 1,
 full_name VARCHAR(120) NOT NULL,
 birth_date DATE NOT NULL,
 priority_code INT NOT NULL,
 photo_length INT NOT NULL DEFAULT 0,
 observed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle)
);
INSERT INTO card_profiles(card_handle,full_name,birth_date,priority_code)
 SELECT card_handle,full_name,birth_date,priority_code FROM card_issuances WHERE status='CONFIRMED';
CREATE TABLE card_operations (
 id CHAR(36) PRIMARY KEY,
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 kind VARCHAR(12) NOT NULL,
 expected_revision INT NOT NULL,
 full_name VARCHAR(120), birth_date DATE, priority_code INT,
 photo_length INT NOT NULL DEFAULT 0,
 photo_digest CHAR(64),
 created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 confirmed_at TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle),
 FOREIGN KEY(terminal_id) REFERENCES terminals(terminal_id),
 INDEX(card_handle,created_at)
);
