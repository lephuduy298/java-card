# Card encrypted storage — P1 layout

Status: **P2 key envelopes/PIN, P3 profile/photo, P4 financial records and P5 feature/error integration are implemented** for the JCIDE demo. Results: [P2](../docs/59-ket-qua-p2-goi-khoa-k-va-pin.md), [P3](../docs/60-ket-qua-p3-ma-hoa-ho-so-va-anh-tren-the.md), [P4](../docs/61-ket-qua-p4-ma-hoa-vi-ve-va-bien-nhan-demo.md), [P5](../docs/62-ket-qua-p5-nhan-dien-the-ma-hoa-va-loi-ung-dung.md). Business payloads remain unchanged; P5 adds the feature query below. Physical-card, power-loss or refresh expansion is excluded from the user's demo scope. P1 here is distinct from the earlier MySQL P1 in plan54.

All integers are unsigned big-endian. All lengths below are bytes. The applet uses AES-128-CBC with PKCS#7, including a full padding block when the input is block-aligned. Authenticate with a full 16-byte AES-CMAC under a separate key. Verify the tag before decrypting or inspecting padding. Validate authenticated lengths/types/generation against the selected record and expected operation before releasing plaintext. A generic protected-data failure covers invalid tags, padding or inconsistent authenticated content.

## Keys and access

`K = Kenc[16] || Kmac[16]`, generated on card at issuance, protects all records. Two envelopes hold the same K: a PIN envelope and an internal system envelope. Neither envelope is plaintext key storage. Two separate persistent AES key objects hold the system wrapping ENC/MAC keys; these are generated on card and independent of the existing authority `creditKey` and backend database keys.

Two `TYPE_AES_TRANSIENT_DESELECT` working key objects hold either PIN-derived wrapping keys or Kenc/Kmac. Their phases do not overlap. PIN KEK material is `PBKDF2-HMAC-SHA-256(ASCII PIN, salt16, rounds, 32)`, split into independent ENC/MAC halves. After measuring 10,000/20,000/30,000 rounds, the user explicitly selected **10,000 rounds for this demo**. Encode u32 value `00 00 27 10` in PIN-envelope bytes8..11 and accept exactly this configured count in v1; never accept arbitrary iteration counts supplied by a host. Keep system-envelope iterations zero.

On PIN change, copy K to temporary APDU space before replacing working keys with the new PIN KEKs; create the inactive PIN envelope and publish it atomically with `OwnerPIN.update` and the operation result. Record ciphertext and the system envelope remain unchanged. Administrative reset obtains the same K via the system envelope after the existing reset authorization; it creates a new PIN envelope and preserves mandatory PIN-change policy.

System opening is an internal handler operation following the existing authorization, nonce, UUID and revision/counter checks. It does not validate OwnerPIN or create customer read access. There is no host-controlled system-unlock flag or general decrypt command. Customer working keys may survive only for a valid PIN session; system entry, END_SESSION, crypto/envelope failures, PIN replacement, deselect/reset and invalid PIN attempts clear the appropriate keys/context. Preserve existing session semantics for recoverable read/proof responses that keep OwnerPIN validated, including missing receipts. Shared cipher objects must be initialized with the intended key for every use.

## Encrypted record v1

| Offset | Length | Field |
| --- | ---: | --- |
| 0 | 1 | format = 1 |
| 1 | 1 | record type |
| 2 | 1 | data-key version; initial version 1 |
| 3 | 1 | flags; zero in v1 |
| 4 | 4 | generation; positive, no silent wrap |
| 8 | 2 | chunk index, zero-based |
| 10 | 2 | chunk count |
| 12 | 2 | plaintext length |
| 14 | 2 | ciphertext length, positive multiple of 16 |
| 16 | 16 | record-set UUID; shared by all chunks of one photo version |
| 32 | 16 | fresh secure-random IV |
| 48 | C | ciphertext, `C = 16 * (floor(plaintextLength / 16) + 1)` |
| 48 + C | 16 | full CMAC |

Total length is `64 + C`. MAC input is `54 52 45 43 01 00 00 00` (`TREC`, v1) || cardHandle16 || header32 || IV16 || ciphertext. Feed the segments incrementally; the maximum-record MAC input is 264 bytes, so it must not be assembled into `incoming[255]`. Compare every tag byte before choosing the result.

| Type | Logical contents | Plaintext bound | Fixed slot capacity |
| --- | --- | ---: | ---: |
| 1 | Profile including display card code, name, DOB, category, phone | 180 | 256 |
| 2 | Photo chunk | 176 | 256 |
| 3 | Financial snapshot: wallet, pass/bookings and related flags | 128 | 208 |
| 4 | Wallet receipt | 31 | 96 |
| 5 | Travel receipt, periods, requested start, pricing and flags | 144 | 224 |
| 6 | Last authorized credit operation | 96 | 176 |
| 7 | Last maintenance proof | 127 | 192 |
| 8 | Counter-travel authorization | 106 | 176 |
| 9 | Photo manifest: length/count and reserved metadata | 16 | 96 |

Capacity includes worst-case padding; shorter records use their actual authenticated ciphertext length. Unused slot tails must not hold plaintext. Non-photo records use chunkIndex=0/chunkCount=1. Per-type plaintext serializers are implemented and verified in their later integration milestones; these capacities are bounds, not an already implemented financial schema. No legacy plaintext backup remains in the completed store. Only the minimal technical identity, routing, counters and publication metadata may remain outside encrypted records; customer PII and financial values must not be moved to those fields.

P3 implements types1/2/9; P4 implements types3..8. Profile/photo generations follow the existing revision limit. P4 financial versions use nonzero u16 bit patterns in the low16 bits of u32, checked against per-type roots and refused before wrap to zero; the business counter still stops at32767. Profile/photo UUID16 and generation publish with receipt/revision. Financial UUIDs are authenticated in the header; rooted type/version/handle select the current record. The profileLength/photoLength roots remain bounds checked against authenticated contents. Ciphertext is written directly into inactive EEPROM slots from local APDU plaintext, preserving incoming. Partial photo chunks are encrypted with their current staged length and validated before append, then must match final expected length before publication.

P4 type3 payload96: counter2@0, balance4@2, pass9@6, bookings72@15, count@87, active@88, latest kind@89, scheduled@90, priced@91, authority-credit@92, counter-travel@93, reserved-zero94..95. Type5 payload144: receipt49@0, count@49, bookings72@50, requestedStart4@122, pricing13@126, priced@139, scheduled@140, reserved-zero141..143. Types4/6/7/8 retain their existing31/96/127/106-byte business bodies. Roots and counter/result publish together. Read handlers verify before decoding; cache values and flags are cleared after each APDU. Only technical counter/version/selector/lifecycle metadata persists separately.

Photos keep the existing 2,048-byte plaintext limit, split internally into at most 12 chunks of 176 bytes (11 full chunks and a final 112 bytes at maximum image size). Allocate 12 fixed 256-byte record slots per bank. The encrypted manifest selects exact photo length, count and record-set UUID; every selected chunk must match its UUID/generation/count and expected index/length. An initial empty image has length/count zero and no selected chunks; upload still requires at least one byte as before. Existing APDU offset/length and host upload chunks stay unchanged: P3 implements the adapter to split/assemble across encrypted chunk boundaries. Source tests also retain compatibility with the legacy input limit253 bytes, while normal hosts/native acceptance use at most220. Administrative content authentication streams decrypted chunks under the existing authority key and preserves its MAC state across storage crypto; it never MACs the ciphertext as a substitute for the authorized content.

## Key envelope v1

| Offset | Length | Field |
| --- | ---: | --- |
| 0 | 1 | format = 1 |
| 1 | 1 | wrap type: 1 PIN, 2 internal system |
| 2 | 1 | data-key version |
| 3 | 1 | KDF ID: 1 PBKDF2-HMAC-SHA-256, 0 system |
| 4 | 4 | envelope generation |
| 8 | 4 | iteration count; zero for system |
| 12 | 2 | plaintext length = 32 |
| 14 | 2 | ciphertext length = 48 |
| 16 | 16 | salt; fresh random for PIN, zero for system |
| 32 | 16 | fresh secure-random IV |
| 48 | 48 | CBC ciphertext of K32 + 16-byte padding |
| 96 | 16 | full CMAC |

Envelope length is **112**. MAC input is `54 4B 45 59 01 00 00 00` (`TKEY`, v1) || cardHandle16 || header32 || IV16 || ciphertext48. The wrap type is authenticated and checked against the chosen entry path. This is a storage envelope, distinct from the existing RSA authority-enrollment `TKEY` message. Its ENC/MAC keys and complete domain encoding differ.

Allocate two PIN-envelope slots and one system-envelope slot. The system envelope is created once at issuance and not rewritten on PIN change/reset. KDF salt/rounds reside inside the authenticated PIN envelope, not in a separately published structure. Validate supported format/KDF and configured round bounds before deriving. A PIN failure first follows OwnerPIN retry/lock semantics; a valid PIN followed by an invalid envelope is a protected-data error, not another PIN guess.

P2 implements envelope generations1..32767 inside the u32 field; further PIN changes at the limit are refused with6985, without wraparound. Unexpected envelope header/format/KDF/round values fail closed with6984 in the P2 key store. Unsupported native providers fail with6A81. The future record/host compatibility handling below is not a new P2 APDU contract.

After publication, P2 erases the superseded PIN envelope; after abort it erases the unpublished envelope. Recovery SELECT repeats inactive-slot cleanup outside transactions, preserving the slot selected by the committed pointer. Before initial publication (generation zero), cleanup removes incomplete envelopes; issuance retry generates fresh material. This does not claim that abrupt physical power loss has been tested.

## Publication and reservations

Write complete ciphertext/header/tag into inactive slots before publication; verify that the selected new records are complete. A small transaction publishes slot selectors, expected generation/record-set references, existing UUID/revision/counter and necessary PIN/result state together. Do not put the image or full ciphertext into a transaction. Until commit, old active records remain usable. After commit, the new selected group and its receipt must agree. Encrypted receipts remain usable by the existing recovery commands after a lost response; retries do not repeat the financial effect.

Reserve 64 bytes for publication metadata in the P1 capacity model. P1 tests a transaction containing **OwnerPIN.update + all 64 metadata bytes + one slot pointer**; 113 bytes are charged on this native VM, leaving 399/512. This is a measured component transaction, not the final field serialization or a proof that all combined business transactions already fit. Final publication fields, PIN-result/UUID handling, commit and abort paths must be measured again when integrated. Technical UUID state that remains separate must be included in that measurement.

| Reservation | Payload bytes |
| --- | ---: |
| Two profile slots | 512 |
| Two photo banks, 12 × 256 each | 6,144 |
| Two financial slots | 416 |
| Two wallet receipt slots | 192 |
| Two travel receipt slots | 448 |
| Two credit-result slots | 352 |
| Two maintenance-proof slots | 384 |
| Two counter-authorization slots | 352 |
| Two photo-manifest slots | 192 |
| Two PIN envelopes | 224 |
| One system envelope | 112 |
| Publication metadata | 64 |
| **Total payload** | **9,392** |

Native allocation of these byte arrays succeeds alongside the unmodified applet's existing persistent data. Array/object/key overhead is additional; the allocation experiment includes actual VM overhead but the 9,392 figure counts payload only. EEPROM getter returns 32767 before/after and is capped, so it does not provide a trustworthy exact free-EEPROM delta. This is a simulator capacity result, not a physical-card capacity claim.

## RAM ownership

New permanent transient footprint measured on native: SHA-256 provider 107, CBC provider 34, two working AES keys 17 each = **175**; free transient RAM is **125** after both encryption/decryption warm-up. Two persistent system keys add no reported transient allocation. Borrow the existing ECB provider for CMAC, with explicit reinitialization, rather than introducing another ECB provider.

P4 adds transient balance4 and pass9 caches, using13 of the125 bytes; native final free RAM is112. Bookings72 borrows maintenanceProof only when no maintenance proof is live; proof preparation/encryption is a separate handler phase. Cache/staging and scalar flags are wiped at APDU completion. This is the implemented demo layout; the P1 table below describes the earlier component reservation.

| Phase | Borrowed region | Lifetime rule |
| --- | --- | --- |
| PIN KDF | incoming[0..201] | Only after request validation/OwnerPIN checks and retention of fields still needed for commit |
| Raw K during rewrap | APDU[224..255] | Local APDU reference only; keep during KDF, then transfer to the CBC input and wipe |
| CBC input / record decoding | incoming[0..191] or local APDU slice | KDF has finished; no overlap with unconsumed request fields |
| Full record output | APDU[0..255] | Header32 + IV16 + ciphertext up to192 + tag16; raw K tail no longer live |
| CMAC | creditMacWork[0..47] | Separate from authority MAC execution; process input segments incrementally |
| Authority proofs and financial staging | Existing non-borrowed buffers | Preserve while live; in particular do not use creditWork[128] for generic KDF/CBC scratch |

KDF offsets within incoming: PIN `0..5`, salt `6..21`, HMAC pad `22..85`, inner digest `86..117`, U `118..149`, XOR accumulator `150..181`, salt||INT32(1) `182..201`; `202..254` unused by this KDF. CMAC uses `0..15` for a subkey, `16..31` for state, `32..47` for a pending block. Keep loop counters as local scalars, not persistent scratch fields.

On completion or failure, wipe borrowed plaintext/KDF/MAC/APDU key slices and clear keys as required by context. No field may retain an APDU-buffer reference. A 64-byte diagnostic spare allocation also succeeds, leaving 61 bytes; it is **not** part of the product layout. The chosen layout adds no new large scratch array. The final integrated CAP must still repeat the budget measurement and full business tests.

## Host feature and errors — P5

INS `21`, CLA80/P1P2=0000, empty input, returns exactly5 bytes: schema1, recordFormat1, ready1, keyVersion1, groups1. In v1 values are `01 01 00 00 07` on a blank card and `01 01 01 01 07` on an issued card (including a locked PIN). Groups bit0=profile, bit1=photo, bit2=financial state/receipts. Unknown/reserved bits are rejected by this demo client. Ready means provisioned, not PIN-authorized or a completed integrity check. The query does not initialize crypto providers or expose keys/plaintext.

CardClient probes SELECT → GET_STATUS → INS21 before returning connect success. Require schema1/format1/groups7 and ready/keyVersion0 for lifecycle0, ready/keyVersion1 otherwise; reject missing, malformed, inconsistent or incompatible responses before PIN/write, disconnecting and clearing metadata cache. A blank compatible card can proceed to issuance. No fallback to old CAP/GET_STATUS capability bits as evidence of encryption. Probe never runs between authorization and its exact maintenance command.

Test-only INS1E(memory),1F(P1 diagnostics),2F(test faults/inspection) are not production commands. Only21 ships as the storage feature query.

Status semantics:

| SW | Meaning |
| --- | --- |
| `63Cx` | Existing OwnerPIN retry semantics |
| `6982` | Existing authorization/session failure |
| `6985` | Existing state/revision/mandatory-PIN-change restrictions |
| `6984` | Protected record/envelope invalid, including tag/padding/inconsistent content; no partial plaintext or mutation |
| `6A81` | Unsupported crypto/storage capability or format; no plaintext fallback |
| `6A84` | Insufficient memory or APDU workspace |
| `6700` / `6A80` | Existing malformed request validation |

P5 maps6984 to STORAGE_INVALID,6A81 to STORAGE_UNSUPPORTED and6A84 to STORAGE_MEMORY with localized messages; existing INS84 enrollment diagnostics retain their specific messages. No storage error becomes WRONG_PIN/AUTH_REQUIRED or triggers automatic PIN retry. JavaFX clears customer views for these fatal storage kinds; bridge forwards messages using its existing response contract and journal decisions. CMAC does not claim protection of the APDU channel or whole-card snapshot restoration; these are not added demo requirements.
