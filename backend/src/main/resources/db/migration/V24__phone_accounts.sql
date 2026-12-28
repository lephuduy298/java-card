ALTER TABLE users
    ADD phone_number VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL UNIQUE,
    ADD activation_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE card_issuances
    ADD phone_number VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD account_requested BOOLEAN NOT NULL DEFAULT FALSE,
    ADD account_error VARCHAR(160) NULL;
ALTER TABLE card_profiles ADD phone_number VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL;
ALTER TABLE card_operations ADD phone_number VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL;

-- Serializes account creation and phone changes, including a phone not yet owned by a user.
CREATE TABLE account_phone_claims (
    phone_number VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NULL,
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL UNIQUE,
    CONSTRAINT fk_phone_claim_user FOREIGN KEY(user_id) REFERENCES users(id)
) ENGINE=InnoDB;
CREATE TABLE account_codes (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(12) NOT NULL,
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    auth_version BIGINT NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    consumed_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_account_code_user FOREIGN KEY(user_id) REFERENCES users(id),
    CONSTRAINT ck_account_code_purpose CHECK(purpose IN ('ACTIVATE','RESET')),
    INDEX ix_account_code_user(user_id,purpose)
) ENGINE=InnoDB;
CREATE TABLE account_enrollments (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    purpose VARCHAR(12) NOT NULL,
    challenge VARBINARY(80) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    consumed_at TIMESTAMP(6) NULL,
    user_id BIGINT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_enrollment_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle),
    CONSTRAINT ck_enrollment_purpose CHECK(purpose IN ('ENROLL','CODE','STATUS')),
    INDEX ix_enrollment_terminal(terminal_id,created_at)
) ENGINE=InnoDB;
CREATE TABLE account_phone_changes (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    user_id BIGINT NULL,
    old_phone VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NULL,
    new_phone VARCHAR(10) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    change_login BOOLEAN NOT NULL DEFAULT FALSE,
    reason VARCHAR(240) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'PENDING',
    created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    confirmed_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_phone_change_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle),
    CONSTRAINT ck_phone_change_status CHECK(status IN ('PENDING','CONFIRMED','FAILED')),
    INDEX ix_phone_change_card(card_handle,status)
) ENGINE=InnoDB;
