CREATE TABLE terminals (
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    role VARCHAR(24) CHARACTER SET ascii NOT NULL,
    key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE card_issuances (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    client_request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    card_code VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    birth_date DATE NOT NULL,
    priority_code TINYINT NOT NULL,
    request_digest CHAR(64) CHARACTER SET ascii NOT NULL,
    status VARCHAR(24) CHARACTER SET ascii NOT NULL DEFAULT 'ISSUING',
    evidence_level VARCHAR(24) CHARACTER SET ascii NOT NULL DEFAULT 'TERMINAL_REPORTED',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    confirmed_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_issuance_terminal FOREIGN KEY(terminal_id) REFERENCES terminals(terminal_id),
    CONSTRAINT ck_priority CHECK(priority_code BETWEEN 0 AND 3),
    CONSTRAINT ck_issuance_status CHECK(status IN ('ISSUING','UNKNOWN','CONFIRMED')),
    INDEX idx_issuance_owner(created_by,created_at),
    INDEX idx_issuance_status(status,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
