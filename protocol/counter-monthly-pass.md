# Counter-authorized monthly passes v1

Extends [counter-maintenance.md](counter-maintenance.md) using the same enrolled card AES-128 key, context87, authorization88 and standard AES-CMAC. It grants no customer PIN session. Requires PIN-change policy satisfied and remaining PIN attempts. Legacy travel commands keep their existing authentication checks.

| INS | Input | Result |
|---|---|---|
| `19` | empty | version1, enrolled1; feature detection before intent creation |
| `1B` | empty | version1, enrolled1; separately detects counter-authorized cash passes |
| `8E` | empty after kind5 authorization | version1, priority1, features1, walletCounter2, balance4, bookingCount1, bookings9 each |
| `8F` | authenticated priced purchase command36 or40 | signed purchase proof, at most172 bytes |
| `1A` | empty | latest counter purchase proof; no PIN; read-only recovery |

All integers are unsigned big-endian. Kind5 content is empty and authorizes one travel snapshot only. Snapshot feature bits describe scheduled bookings and pricing. Kind6 content is exactly UUID16 || expectedCounter2 || scope1 || transactionDate4 || allowWallet1 || optionalRequestedStart4 || priceVersion4 || basePrice4 || discounts4. Payment1 debits the wallet; payment0 records a staff-collected cash pass with zero wallet charge and unchanged balance. The exact payment byte is covered by both authorization and result authentication. Backend requires feeConfirmed to be the opposite of allowWallet; cash requires staff authority and is unavailable through device-only self-service reservations. Feature1B must succeed before creating a cash intent, while older feature19-only cards remain usable for wallet purchases. Calendar, fare and receipt rules use the existing priced scheduled implementation. Scope1=bus,2=metro,3=both. Dates are year2/month1/day1. Web uses the40-byte form with the automatically calculated start.

The106-byte authorization body and16-byte tag are as defined in the maintenance protocol, with purpose kinds5/6. Content authenticator is AES-CMAC(`TMAD` || version1 || kind1 || length2 || content). Handle, UUID, metadata revision, complete command, fresh nonce and terminal binding must match before execution. The one-use capability is cleared on any unrelated command, failure, end-session or deselect.

Proof is receiptLength1 || rawTravelReceipt || authorizationBinding16 || resultTag16. The raw receipt is the existing scheduled priced travel receipt: fixed49 bytes, bookingCount1/bookings9 each, optionalRequestedStart4, pricing13. Maximum raw length is139. Authorization binding is AES-CMAC(authorizationBody106). Result tag is AES-CMAC(`TPVR` || version1 || authorizationBody106 || receiptLength1 || rawTravelReceipt). Backend checks both tags, exact stored authorization and the full reserved decision. The result message is at most251 bytes.

Applet computes the proof before commit and atomically stores the wallet/pass/financial receipt plus the106-byte authorization body. GET1A reconstructs the identical proof from that durable state. If a different financial operation overwrote the latest receipt, GET1A refuses. Hosts must save the signed proof before HTTP confirmation, and never replay8F after WRITE_STARTED. Backend confirmation is idempotent, including signed rejections such as INSUFFICIENT. It never accepts an unsigned legacy confirmation for a COUNTER intent.
