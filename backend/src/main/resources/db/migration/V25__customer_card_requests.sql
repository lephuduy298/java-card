-- Durable idempotency binding for immediate USER transactions through the local simulator.
CREATE TABLE customer_card_requests (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_id BIGINT NOT NULL,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kind VARCHAR(12) NOT NULL,
    payload JSON NOT NULL,
    result JSON NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_customer_request_user FOREIGN KEY(user_id) REFERENCES users(id),
    CONSTRAINT fk_customer_request_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle),
    CONSTRAINT ck_customer_request_kind CHECK(kind IN ('TOP_UP','PASS')),
    INDEX ix_customer_request_owner(user_id,completed_at)
) ENGINE=InnoDB;
