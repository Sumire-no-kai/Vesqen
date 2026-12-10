# Activation codes

This document records the historical pre-signed activation code format still
recognized by GitHub app builds. See [LICENSES.md](LICENSES.md) for the purchase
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

The owner's tool (`server/usage/src/activation-code.js`) and the app
(`app/src/github/.../premium/ActivationCodeVerifier.kt`) implement the format separately. A shared
test vector, signed by a throwaway key whose private half was deleted, keeps them equal: both
test suites verify the same code.

## Code identity

A code's identity consists of its signing key ID and serial. The historical
issuance ledger allocated unique serials for each key. App builds use this
identity when comparing a code against their bundled revocation list.

## Historical keys

The app validates codes against the embedded public keys. The server-side
verification tool can verify a historical code against its public key.

## In the app

- **Where entry appears.** The GitHub build shows the activation section on the Pro features page
  only in builds that charge (`vesqen.premiumEnforced`) and in debug builds. The betas' release
  builds take no codes.
- **Activation links.** `https://vesqen-api.sumirenokai.com/activate#<code>` opens
  `ActivationLinkActivity`, which checks the code and opens the Pro features page. Any app or page
  can open such a link, so a link never replaces a code that is already active (#194 S3). The Pro
  features page takes a typed code only while no code works, so an active code cannot be replaced
  yet; a way to enter another code is due before sales open (#194, round 3 B5). The code sits in
  the fragment, which browsers do not send to the server. The link uses the API host on purpose:
  Chrome keeps a link that stays on the current site in the browser, so a link on
  `vesqen.sumirenokai.com` could never leave the website's purchase page for the app. The Worker serves `/.well-known/assetlinks.json` for Android link verification.
  The current GitHub manifest omits `android:autoVerify` to avoid an automatic network request
  at install or update. When the browser handles the link, the Worker redirects it to the
  website's `/activate/` page, which shows the code for pasting.
- **Storage.** The kept code is stored in the app's private storage and checked again at every
  start. A revoked serial or a key the build no longer trusts removes the unlock. The app never
  contacts a server to activate.
- **Revocation list.** `app/src/github/assets/activation/revoked.txt` has one `keyId:serial` per
  line and ships with each version.

## Server side

The purchase service now uses the codes described in
[LICENSES.md](LICENSES.md). The historical pool and offline issuance commands
have been retired. This document describes the format still recognized by
existing app builds.
