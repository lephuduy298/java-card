-- Technical state observed by a terminal. Never contains a PIN or an authentication secret.
CREATE TABLE card_pin_status (
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    remaining_attempts TINYINT NOT NULL,
    observed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    CONSTRAINT fk_pin_status_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle),
    CONSTRAINT chk_pin_status_attempts CHECK(remaining_attempts BETWEEN 0 AND 5)
) ENGINE=InnoDB;
