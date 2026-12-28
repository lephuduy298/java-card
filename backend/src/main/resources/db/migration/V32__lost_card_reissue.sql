ALTER TABLE card_issuances ADD COLUMN replacement_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL;

CREATE TABLE lost_card_reissues (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    old_card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    new_issuance_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    user_id BIGINT NULL,
    reason TEXT NOT NULL,
    balance TEXT NOT NULL,
    pass_bookings TEXT NOT NULL,
    source_counter INT NOT NULL,
    source_observed_at TIMESTAMP(6) NOT NULL,
    created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    authorization_body BLOB NULL,
    card_proof BLOB NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at TIMESTAMP(6) NULL,
    FOREIGN KEY(old_card_handle) REFERENCES card_issuances(card_handle),
    FOREIGN KEY(new_issuance_id) REFERENCES card_issuances(id),
    FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
