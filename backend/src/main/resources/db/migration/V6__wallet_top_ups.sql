CREATE TABLE card_wallets (
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 counter INT NOT NULL,
 balance BIGINT NOT NULL,
 observed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_profiles(card_handle),
 CHECK(counter BETWEEN 1 AND 32767),
 CHECK(balance BETWEEN 0 AND 10000000)
);
CREATE TABLE top_up_intents (
 id CHAR(36) PRIMARY KEY,
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 expected_counter INT NOT NULL,
 amount BIGINT NOT NULL,
 balance_before BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 counter INT,
 balance_after BIGINT,
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 confirmed_at TIMESTAMP(6),
 FOREIGN KEY(card_handle) REFERENCES card_profiles(card_handle),
 FOREIGN KEY(terminal_id) REFERENCES terminals(terminal_id),
 INDEX(card_handle,status,created_at),
 CHECK(expected_counter BETWEEN 0 AND 32766),
 CHECK(amount BETWEEN 1 AND 5000000),
 CHECK(balance_before BETWEEN 0 AND 10000000),
 CHECK(status IN ('PENDING','UNKNOWN','SUCCESS','REJECTED')),
 CHECK(counter IS NULL OR counter=expected_counter+1),
 CHECK(balance_after IS NULL OR balance_after BETWEEN 0 AND 10000000)
);
