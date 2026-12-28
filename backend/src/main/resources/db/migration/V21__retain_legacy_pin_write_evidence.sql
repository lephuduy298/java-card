-- Legacy PIN clients did not record the backend write boundary. Existing receipts may be on-card already.
UPDATE top_up_intents SET write_started=TRUE WHERE authorization_mode='PIN';
UPDATE travel_intents SET write_started=TRUE WHERE authorization_mode='PIN';
