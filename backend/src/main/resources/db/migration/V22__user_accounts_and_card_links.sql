-- Add the passenger role without deleting existing account or role data.
INSERT INTO roles(name) VALUES ('USER');
ALTER TABLE users ADD auth_version BIGINT NOT NULL DEFAULT 0;

-- A passenger account has at most one current card, and a card has one owner.
CREATE TABLE user_cards (
    user_id BIGINT PRIMARY KEY,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    linked_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    linked_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_user_card_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_user_card_card FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle)
) ENGINE=InnoDB;
