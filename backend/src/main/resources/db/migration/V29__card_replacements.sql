-- Administrative replacement receipts. No wallet or pass values are copied.
CREATE TABLE card_replacements (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NOT NULL,
    old_card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    new_card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason TEXT NOT NULL,
    created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    completed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_replacement_user FOREIGN KEY(user_id) REFERENCES users(id),
    CONSTRAINT fk_replacement_old_card FOREIGN KEY(old_card_handle) REFERENCES card_issuances(card_handle),
    CONSTRAINT fk_replacement_new_card FOREIGN KEY(new_card_handle) REFERENCES card_issuances(card_handle),
    INDEX ix_replacement_user(user_id,completed_at)
) ENGINE=InnoDB;
