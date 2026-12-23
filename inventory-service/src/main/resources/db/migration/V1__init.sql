CREATE TABLE inventory_items (
    sku VARCHAR(64) PRIMARY KEY,
    available INT NOT NULL,
    reserved INT NOT NULL,
    CONSTRAINT inventory_non_negative CHECK (available >= 0 AND reserved >= 0)
);

CREATE TABLE reservations (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE reservation_items (
    id UUID PRIMARY KEY,
    reservation_id UUID NOT NULL REFERENCES reservations (id),
    sku VARCHAR(64) NOT NULL,
    quantity INT NOT NULL
);

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    topic VARCHAR(128) NOT NULL,
    partition_key VARCHAR(128) NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    publish_attempts INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;

CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(128) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE dlt_messages (
    id UUID PRIMARY KEY,
    original_topic VARCHAR(128) NOT NULL,
    dlt_topic VARCHAR(128) NOT NULL,
    message_key VARCHAR(128),
    payload TEXT NOT NULL,
    exception_message TEXT,
    received_at TIMESTAMPTZ NOT NULL,
    replayed_at TIMESTAMPTZ
);

INSERT INTO inventory_items (sku, available, reserved) VALUES
    ('SKU-WIDGET', 10000, 0),
    ('SKU-GADGET', 5000, 0),
    ('SKU-OUT-OF-STOCK', 0, 0),
    ('SKU-PAYMENT-DECLINE', 10000, 0);
