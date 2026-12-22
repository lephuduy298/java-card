ALTER TABLE terminals ADD station INT NOT NULL DEFAULT 1;
ALTER TABLE terminals ADD CONSTRAINT chk_terminal_station CHECK(station BETWEEN 1 AND 3);
