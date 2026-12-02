ALTER TABLE audit_logs
 ADD target_type VARCHAR(32) CHARACTER SET ascii NULL,
 ADD target_id VARCHAR(128) CHARACTER SET ascii NULL,
 ADD reason VARCHAR(500) CHARACTER SET utf8mb4 NULL;
CREATE TABLE reconciliation_requests (
 id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
 kind VARCHAR(12) CHARACTER SET ascii NOT NULL,
 operation_id CHAR(36) CHARACTER SET ascii NOT NULL,
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 terminal_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 created_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 requested_by VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 reason VARCHAR(500) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'REQUESTED',
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 UNIQUE KEY uq_reconciliation_operation(kind,operation_id),
 INDEX idx_reconciliation_terminal(terminal_id,created_by,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
