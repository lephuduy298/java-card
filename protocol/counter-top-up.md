# Counter credit protocol v1

Protocol 2 issuance/profile/travel layouts are unchanged. `GET_COUNTER_CREDIT_FEATURE (17)`
returns `01 || enrolled:byte` even on a blank card; an older applet returns `6D00`.
All commands use CLA80, P1/P2 zero, short APDUs and big-endian values. New INS80..85 do
not need the T=0 aliases used by legacy INS60..69.

| INS | Request | Response |
| --- | --- | --- |
| 83 | part:byte (0/1), issuer RSA modulus chunk128 | empty |
| 84 | cardHandle16, issuanceUUID16 | empty |
| 85 | part:byte (0/1) | encrypted enrollment chunk128 |
| 80 | empty | version1, keyVersion1, expectedCounter:u16, balance:u32, challenge16 |
| 81 | authorization80, AES-CMAC16 | receipt31, authorization80, receipt-CMAC16 |
| 82 | empty | same authenticated receipt127 |

## Enrollment

Only a blank, unenrolled applet accepts83/84. Set modulus parts in order; exponent is
65537. The applet generates an AES-128 key using `RandomData.ALG_SECURE_RANDOM` and stores
it with `AESKey`. It encrypts the following53 bytes to the backend RSA-2048 public key:

`TKEY (ASCII4) || 01 || cardHandle16 || issuanceUUID16 || cardAESKey16`

Encryption uses Java Card `ALG_RSA_PKCS1_OAEP` (OAEP SHA-1 and MGF1-SHA-1), corresponding to
JCA `RSA/ECB/OAEPWithSHA-1AndMGF1Padding`. The resulting256-byte envelope is read in two
parts. No APDU reads a plaintext AES key. INITIALIZE must use the same32 identity bytes.
When the native OAEP factory is absent, the applet performs the same RFC8017 OAEP encoding
inside transient memory and invokes the runtime RSA primitive. The ciphertext format and
backend decryption remain identical. See [JCIDE interoperability](../docs/39-jcide-rsa-oaep-tuong-thich.md).
After enrollment,83/84 are refused permanently; after INITIALIZE, enrollment is refused.
An interrupted enrollment before INITIALIZE can read the same envelope and resume.
Crypto providers and scratch RAM are allocated at84, after applet registration, rather
than in the constructor. Failure returns6A81 (crypto) or6A84 (resources); it does not
initialize/enroll the card or prevent subsequent SELECT/GET_STATUS of the blank applet.

The authenticated issuance client registers this envelope at the backend before INITIALIZE.
Backend decryption checks TKEY/version/card/issuance before saving the ciphertext in V16.
The immutable envelope can be registered again for issuance recovery. A confirmed legacy
card cannot gain enrollment through this endpoint. The issuer private key stays in a
backend-only persistent PKCS8 file; neither the web nor bridge receives it.

## Credit authorization

| Offset | Size | Authorization field |
| --- | --- | --- |
| 0 | 4 | ASCII TPUP |
| 4 | 1 | protocol version1 |
| 5 | 1 | key version1 |
| 6 | 16 | card handle |
| 22 | 16 | immutable intent UUID |
| 38 | 2 | expected wallet counter |
| 40 | 4 | balance before |
| 44 | 4 | amount |
| 48 | 16 | current card challenge |
| 64 | 16 | first16 bytes of SHA-256(terminalId ASCII) |

The tag is full16-byte AES-CMAC over these80 bytes. CMAC follows
[NIST SP800-38B](https://csrc.nist.gov/pubs/sp/800/38/b/upd1/final); known-answer vectors
and applet/JCA interoperability are tested. The dedicated card key serves this protocol only.

Backend issues authorization only to an enabled staff session/delegation with valid service
counter credentials and the same pending intent/card/amount/terminal. The context must match
the reserved snapshot. Card management state and pending travel restrictions remain enforced.
The card checks CMAC, version, card handle, challenge, expected counter, balance and limits.
The terminal binding is an issuer-attested field; the card relies on backend validation of
the terminal credentials, rather than a terminal certificate or the customer's PIN.

A new context replaces the previous challenge. Credit attempts consume the challenge;
END_SESSION/select/deselect invalidate it. Credit commands reset PIN/profile-upload authority
and never authorize profile reads or other PIN-protected operations. Cards with blocked PINs
still refuse new credits. Enrolled cards reject legacy PIN-authorized TOP_UP61.

## Authenticated receipt and recovery

Receipt31 retains the layout in [top-up.md](top-up.md). To authenticate it, copy authorization80,
replace its domain with ASCII TPUR, append receipt31, then append one zero byte (112 bytes
total). Its full AES-CMAC16 is the receipt tag. Response127 is `receipt31 || authorization80 || tag16`.

The card stages the receipt and computes its tag before starting the wallet transaction.
Wallet, counter, receipt, authorization and receipt tag commit together. The10m wallet cap,
1..5m amount range, rejected-over-cap receipt and counter32767 limit are unchanged.

After WRITE_STARTED, the bridge never resends81, even after a definite refusal. It reads82
from the same card or sends its durable proof outbox to the backend. Repeated81 is rejected
by the consumed challenge/counter; use82 to reconcile. A successful later financial operation
replaces the last receipt, so unresolved work must be reconciled first. Backend verifies
the receipt CMAC, operation/card/counter/amount/balances/result and issuer-attested terminal
binding before updating the snapshot. Matching confirmations are idempotent.

V16 marks new intents COUNTER and stores card_proof127. Legacy /confirm cannot settle them;
the legacy reservation endpoint also refuses enrolled cards. Legacy pending journals keep
their PIN mode and cannot be converted to COUNTER_TOPUP journals.

Source harnesses use behavioral Java Card doubles and real JCA AES/RSA primitives. They
check interoperability and functional correctness, not power-loss rollback or hardware support.
