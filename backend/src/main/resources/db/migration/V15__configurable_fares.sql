CREATE TABLE pricing_versions (
 version INT PRIMARY KEY,
 policy_json JSON NOT NULL,
 created_by VARCHAR(64) NOT NULL,
 created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CHECK(version>0)
);
INSERT INTO pricing_versions(version,policy_json,created_by) VALUES(1,
 JSON_OBJECT('version',1,'passPrices',JSON_ARRAY(200000,300000,450000),
 'tripPrices',JSON_ARRAY(8000,15000),'passDiscounts',JSON_ARRAY(0,60,40,80),
 'tripDiscounts',JSON_ARRAY(0,60,40,80)),'SYSTEM');
CREATE TABLE pricing_head (
 id INT PRIMARY KEY,
 version INT NOT NULL,
 FOREIGN KEY(version) REFERENCES pricing_versions(version),
 CHECK(id=1)
);
INSERT INTO pricing_head(id,version) VALUES(1,1);
ALTER TABLE travel_intents ADD pricing_quote JSON NULL;
