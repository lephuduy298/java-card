ALTER TABLE card_wallets ADD pass_scope INT NOT NULL DEFAULT 0,
 ADD pass_start DATE NULL, ADD pass_end DATE NULL;
CREATE TABLE card_management (
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE', version INT NOT NULL DEFAULT 0,
 reason VARCHAR(500), updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_profiles(card_handle),
 CHECK(status IN ('ACTIVE','SUSPENDED','LOST','RETIRED'))
);
CREATE TABLE travel_intents (
 id CHAR(36) PRIMARY KEY,
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 expected_counter INT NOT NULL, balance_before BIGINT NOT NULL,
 kind VARCHAR(8) NOT NULL, route INT NOT NULL, station INT NOT NULL,
 request_date DATE NOT NULL, allow_wallet BOOLEAN NOT NULL, fee_confirmed BOOLEAN NOT NULL,
 fee BIGINT NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 digest CHAR(64) NOT NULL, created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 predicted_charge BIGINT NOT NULL, predicted_balance BIGINT NOT NULL,
 predicted_result VARCHAR(16) NOT NULL, predicted_reason VARCHAR(32) NOT NULL,
 predicted_pass_scope INT NOT NULL, predicted_pass_start DATE, predicted_pass_end DATE,
 counter INT, balance_after BIGINT, charge BIGINT, result VARCHAR(16), reason VARCHAR(32),
 pass_scope INT, pass_start DATE, pass_end DATE,
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6), confirmed_at TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_profiles(card_handle),
 FOREIGN KEY(terminal_id) REFERENCES terminals(terminal_id),
 INDEX(card_handle,status,created_at),
 CHECK(kind IN ('TRIP','RENEW')), CHECK(status IN ('PENDING','UNKNOWN','SUCCESS','REJECTED')),
 CHECK(expected_counter BETWEEN 0 AND 32766), CHECK(counter IS NULL OR counter=expected_counter+1)
);
