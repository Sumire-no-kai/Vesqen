CREATE TABLE purchases (
    id TEXT NOT NULL PRIMARY KEY CHECK(length(id) = 24 AND id NOT GLOB '*[^0-9a-f]*'),
    checkout_session TEXT NOT NULL UNIQUE,
    payment_intent TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    revoked_at INTEGER,
    revoke_reason TEXT CHECK(revoke_reason IN ('refund', 'dispute', 'region', 'manual')),
    code_fingerprint TEXT UNIQUE CHECK(length(code_fingerprint) = 64 AND code_fingerprint NOT GLOB '*[^0-9a-f]*'),
    code_generation INTEGER NOT NULL DEFAULT 0 CHECK(code_generation >= 0),
    google_subject_hash TEXT,
    activation_count_from INTEGER,
    region_refund_submitted_at INTEGER,
    CHECK((revoked_at IS NULL) = (revoke_reason IS NULL)),
    CHECK(code_fingerprint IS NOT NULL OR revoked_at IS NOT NULL)
) STRICT;

CREATE TABLE activations (
    id TEXT NOT NULL PRIMARY KEY CHECK(length(id) = 24 AND id NOT GLOB '*[^0-9a-f]*'),
    purchase_id TEXT NOT NULL REFERENCES purchases(id),
    public_key_fingerprint TEXT NOT NULL CHECK(length(public_key_fingerprint) = 64 AND public_key_fingerprint NOT GLOB '*[^0-9a-f]*'),
    created_at INTEGER NOT NULL,
    revoked_at INTEGER,
    signed_license TEXT,
    UNIQUE(purchase_id, public_key_fingerprint)
) STRICT;

CREATE INDEX activations_purchase_created ON activations(purchase_id, created_at);
