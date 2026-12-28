ALTER TABLE card_wallets ADD pass_bookings JSON NULL;
ALTER TABLE travel_intents ADD scheduled BOOLEAN NOT NULL DEFAULT FALSE,
 ADD predicted_pass_bookings JSON NULL, ADD pass_bookings JSON NULL;
