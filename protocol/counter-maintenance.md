# Counter-authorized card administration v1

Short APDUs use CLA `80`, P1/P2 `00`. All numbers are unsigned big-endian. Requires an issued card enrolled with the existing issuer-protected AES-128 key. No customer VERIFY_PIN occurs. The applet resets any customer PIN session when entering this protocol; administration kinds1/2/4/7 cannot enable customer reads or travel. Separate travel capabilities5/6 are defined in [counter-monthly-pass.md](counter-monthly-pass.md).

| INS | Command | Input | Result |
|---|---|---|---|
| `22` | Unlock feature (read-only, no PIN) | empty | version1, unlock-supported1 |
| `86` | Feature | empty | version1, enrolled1 |
| `87` | Context | empty | version1, enrolled1, revision2, photoLength2, pinChangeRequired1, nonce16 |
| `88` | Authorize | authorization122 | empty; single exact command capability |
| `89` | Write profile | nameLength1, UTF-8 name, year2, month1, day1, category1 | proof127 |
| `8A` | Reset PIN (kind4) or unlock with existing PIN (kind7) | empty | proof127 |
| `8B` | Photo chunk | offset2, data up to220 | empty |
| `8C` | Commit photo | empty | proof127 |
| `8D` | Latest proof | empty | proof127 matching latest maintenance UUID/revision |

Authorization body106: `TMAP`4, version1, kind1 (`1` profile, `2` photo, `4` reset, `7` unlock), cardHandle16, operationUUID16, expectedRevision2, dataLength2, contentAuthenticator16, reservedZero16, nonce16, terminalBinding16. Append AES-CMAC16 of body106. Terminal binding is the first16 bytes of SHA-256(ASCII terminalID), computed on backend.

Content authenticator is standard AES-CMAC under the enrolled card key over `TMAD`4 || version1 || kind1 || dataLength2 || data. Profile data is exactly the input of `89`; photo data is the complete prepared image; reset data is empty. No additional digest primitive is needed on card. The inactive photo bank may be staged only after authorization and is committed only when the complete image matches the authorized authenticator.

Proof: authorizationBody106 || resultingRevision2 || photoLength2 || pinChangeRequired1 || tag16. To compute its tag, replace byte3 (`P`) of the preceding111 bytes with `R` and apply AES-CMAC; transmit the original `P` in the proof. State change, revision/UUID and durable proof commit in the same Java Card transaction. Backend compares the exact stored authorization body, verifies the MAC and checks the resulting state before updating its snapshot.

Nonce and command capability are transient, consumed once and cleared on SELECT/deselect, end-session, unrelated instructions or errors. Reset is fixed to ASCII `111111`, restores retry count, sets mandatory-change state and creates receipt kind4. It does not validate a customer PIN session. While this flag is set, customer profile/photo/wallet/travel commands are refused; authenticated counter operations and customer PIN change remain available. Customer PIN change must choose a value different from `111111` and atomically clears the flag.

Legacy PIN commands retain their PIN checks. After WRITE_STARTED, hosts only retrieve the durable proof or retry its HTTP acknowledgment. A stale nonce, wrong card/revision, altered content, unrelated grant or old CAP never triggers a fallback to unauthenticated writes.

Unlock kind7 uses command8A with empty content, a separately authenticated authorization and receipt kind7. It restores the OwnerPIN retry counter without changing the PIN value, wrapped storage key or existing mandatory-change flag, and never validates a customer session. OwnerPIN retry changes are outside Java Card transactions: a persistent pending-unlock flag and its receipt commit together; the unblock is completed immediately or before processing the next command after interruption. This keeps retrieval of a committed proof consistent with the retry state.

The host requires feature22 to return exactly `01 01` before reserving a new UNLOCK_PIN operation or writing a journal entry. Unsupported or malformed responses produce a human-readable compatibility error; they never fall back to RESET_PIN. Recovery of a previously committed result still uses its original durable proof.

Backend V31 retains a card lock after a zero-attempt observation. Later positive observations and ordinary PIN changes cannot clear it. Only first confirmation of an ADMIN UNLOCK_PIN/RESET_PIN operation with the exact card proof clears it. Replayed old confirmations do not unlock a newly blocked card. Existing LOST/RETIRED restrictions prohibit an unlock authorization. A separate SUSPENDED restriction is preserved after restoring PIN access and still requires its own administrative release.

## Lost-card restoration (kind 8)

Capability INS 23 returns 01 01. AUTHORIZE_COUNTER_MAINTENANCE (88) accepts kind 8 with size 5..77. The existing TMAD/CMAC content binding covers balance u32, count u8, then up to eight scope u8/start YYYY-MM-DD (u16,u8,u8)/end (same) periods. The server fixes all values from the lost-card snapshot; neither browser nor counter supplies an amount.

RESTORE_LOST_CARD INS 90 applies that exact command only to a newly initialized, enrolled chip with revision 1, wallet counter 0 and no photo. Financial state and the existing authenticated maintenance receipt publish in one Java Card transaction. The result has counter 1, revision 2, kind 8 and pinChangeRequired=1; no financial sale or top-up receipt is fabricated. GET_COUNTER_MAINTENANCE_PROOF (8D) recovers the 127-byte proof. Unknown writes must read this proof, never replay RESTORE.
