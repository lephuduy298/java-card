-- Created in the same transaction as a confirmed card receipt. No historical backfill.
CREATE TABLE card_usage_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    card_counter INT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(12) NOT NULL,
    amount BIGINT NOT NULL,
    balance_after BIGINT NOT NULL,
    route INT NULL,
    station INT NULL,
    payment_method VARCHAR(12) NOT NULL,
    reason VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_card_event_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_card_event_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle) ON DELETE CASCADE,
    CONSTRAINT ck_card_event_kind CHECK(kind IN ('TOP_UP','RENEW','TRIP')),
    CONSTRAINT ck_card_event_status CHECK(status IN ('SUCCESS','REJECTED')),
    UNIQUE KEY uq_card_event_counter(card_handle,card_counter),
    UNIQUE KEY uq_card_event_request(kind,request_id),
    INDEX ix_card_events_owner(user_id,card_handle,card_counter)
) ENGINE=InnoDB;
