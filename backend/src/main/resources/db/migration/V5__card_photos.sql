CREATE TABLE card_photos (
 card_handle CHAR(32) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 content VARBINARY(2048) NOT NULL,
 FOREIGN KEY(card_handle) REFERENCES card_issuances(card_handle)
);
