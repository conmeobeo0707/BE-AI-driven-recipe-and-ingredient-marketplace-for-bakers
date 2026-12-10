-- Allergens: an Admin-managed catalog, like hobbies. Customers pick the ones they react to and
-- catalog ingredients are tagged with the ones they contain; a recipe's allergens are derived
-- from its ingredients, so they have no table of their own.

CREATE TABLE IF NOT EXISTS allergens (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_allergens_name_ci ON allergens (lower(btrim(name)));

CREATE TABLE IF NOT EXISTS customer_allergens (
    customer_id UUID NOT NULL REFERENCES customers (id) ON DELETE CASCADE,
    allergen_id UUID NOT NULL REFERENCES allergens (id),
    created_at TIMESTAMP(6),
    PRIMARY KEY (customer_id, allergen_id)
);
CREATE INDEX IF NOT EXISTS idx_customer_allergens_allergen ON customer_allergens (allergen_id);

CREATE TABLE IF NOT EXISTS ingredient_allergens (
    ingredient_id UUID NOT NULL REFERENCES ingredients (id) ON DELETE CASCADE,
    allergen_id UUID NOT NULL REFERENCES allergens (id),
    PRIMARY KEY (ingredient_id, allergen_id)
);
CREATE INDEX IF NOT EXISTS idx_ingredient_allergens_allergen ON ingredient_allergens (allergen_id);
