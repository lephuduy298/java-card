CREATE TABLE card_code_sequences (
    code_year SMALLINT UNSIGNED PRIMARY KEY,
    last_number BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_card_code_year CHECK(code_year BETWEEN 1 AND 9999),
    CONSTRAINT ck_card_code_number CHECK(last_number BETWEEN 0 AND 999999999999999999)
) ENGINE=InnoDB;

-- Preserve all existing card codes. If a sequential code already exists,
-- start above it rather than allocating that number again.
INSERT INTO card_code_sequences(code_year,last_number)
SELECT CAST(SUBSTRING(card_code,3,4) AS UNSIGNED),
       MAX(CAST(SUBSTRING(card_code,7) AS UNSIGNED))
FROM card_issuances
WHERE REGEXP_LIKE(card_code,'^TC[0-9]{10,22}$','c')
  AND CAST(SUBSTRING(card_code,3,4) AS UNSIGNED) BETWEEN 1 AND 9999
GROUP BY CAST(SUBSTRING(card_code,3,4) AS UNSIGNED);
