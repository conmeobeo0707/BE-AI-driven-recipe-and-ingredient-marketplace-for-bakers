ALTER TABLE request_quote ADD COLUMN IF NOT EXISTS order_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uk_request_quote_order ON request_quote (order_id);
