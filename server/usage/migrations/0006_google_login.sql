CREATE TABLE google_logins (
 state TEXT PRIMARY KEY NOT NULL,
 challenge TEXT NOT NULL,
 nonce TEXT NOT NULL,
 verifier TEXT NOT NULL,
 created_at INTEGER NOT NULL
);
CREATE INDEX google_login_age ON google_logins(created_at);
CREATE TABLE google_tickets (
 fingerprint TEXT PRIMARY KEY NOT NULL,
 subject_hash TEXT NOT NULL,
 challenge TEXT NOT NULL,
 created_at INTEGER NOT NULL,
 used_at INTEGER
);
CREATE INDEX google_ticket_age ON google_tickets(created_at);
CREATE INDEX purchases_google_subject ON purchases(google_subject_hash);
