-- NULL on pre-migration and revoked purchases. Only new fulfillment starts delivery.
ALTER TABLE purchases ADD COLUMN email_status TEXT CHECK(email_status IN ('sending','sent','failed','skipped'));
ALTER TABLE purchases ADD COLUMN email_attempts INTEGER NOT NULL DEFAULT 0 CHECK(email_attempts BETWEEN 0 AND 3);
ALTER TABLE purchases ADD COLUMN email_last_attempt_at INTEGER;
ALTER TABLE purchases ADD COLUMN email_next_at INTEGER;
ALTER TABLE purchases ADD COLUMN email_generation INTEGER;
ALTER TABLE purchases ADD COLUMN email_locale TEXT CHECK(email_locale IN ('zh','zh-hant','ja','en'));
CREATE INDEX purchases_mail_quota ON purchases(email_last_attempt_at) WHERE email_status IN ('sending','sent');
CREATE INDEX purchases_mail_due ON purchases(email_next_at) WHERE email_next_at IS NOT NULL;
