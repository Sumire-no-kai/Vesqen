# Activation codes

This document records the historical pre-signed activation code format used by older GitHub app builds. See [LICENSES.md](LICENSES.md) for the purchase
codes and installation-bound licenses introduced by #277.

## What a code is

A code is 73 bytes written in [Crockford base32](https://www.crockford.com/base32.html) as 117
characters, shown in groups of five:

| Bytes | Field | Notes |
| --- | --- | --- |
| 0 | Format version | `1` |
| 1 | Key id | `1`–`127` production keys, `129` (`0x81`) the debug test key |
| 2 | Product | `1` = Pro features, including ones added later |
| 3–6 | Serial | Unsigned 32-bit, big-endian, starting at 1 per key |
| 7–8 | Issue day | Days since 2026-01-01 UTC, unsigned 16-bit |
| 9–72 | Signature | ECDSA P-256 over SHA-256 of `"vesqen.activation.v1\n"` followed by bytes 0–8, as r ‖ s |

ECDSA P-256 is the algorithm the app already uses for output verification records. Android 9 (API 28),
the minimum version, verifies it without an extra library. Ed25519 would need one before Android 13.

Parsing ignores spaces, dashes and line breaks, is case-insensitive, and reads `O` as `0` and `I`
or `L` as `1`. A nonzero padding bit in the last character makes the code invalid.

## Code identity

A code's identity consists of its signing key ID and serial. The historical
issuance ledger allocated unique serials for each key. App builds use this
identity when comparing a code against their bundled revocation list.

## Historical keys

The app validates codes against the embedded public keys. The server-side
verification tool can verify a historical code against its public key.

## In the app

Current GitHub builds redeem purchase codes for installation-bound licenses. See
[LICENSES.md](LICENSES.md) for the App contract.

## Server side

The purchase service now uses the codes described in
[LICENSES.md](LICENSES.md). The historical pool and offline issuance commands
have been retired. This document describes the format still recognized by
existing app builds.
