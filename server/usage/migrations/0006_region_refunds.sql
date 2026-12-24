ALTER TABLE purchases ADD COLUMN region_refund_id TEXT;
ALTER TABLE purchases ADD COLUMN region_refund_status TEXT
    CHECK(region_refund_status IN ('pending', 'requires_action', 'succeeded', 'failed', 'canceled'));
ALTER TABLE purchases ADD COLUMN region_refund_event_at INTEGER;
CREATE UNIQUE INDEX purchases_region_refund ON purchases(region_refund_id)
    WHERE region_refund_id IS NOT NULL;

-- A payment may have multiple refunds. Hold only events racing an unbound
-- regional refund until Stripe identifies the refund created by this service.
CREATE TABLE early_region_refunds (
    refund_id TEXT PRIMARY KEY,
    payment_intent TEXT NOT NULL REFERENCES purchases(payment_intent) ON DELETE CASCADE,
    region_refund_status TEXT NOT NULL,
    region_refund_event_at INTEGER NOT NULL
) STRICT;
CREATE INDEX early_region_refunds_payment ON early_region_refunds(payment_intent);
