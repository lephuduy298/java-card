ALTER TABLE card_pin_status ADD COLUMN locked BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE card_pin_status SET locked=TRUE WHERE remaining_attempts=0;
