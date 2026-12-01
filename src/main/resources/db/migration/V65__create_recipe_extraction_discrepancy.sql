CREATE TABLE IF NOT EXISTS recipe_extraction_discrepancy (
    id UUID PRIMARY KEY,
    recipe_id UUID NOT NULL,
    recipe_ingredient_id UUID,
    type VARCHAR(30) NOT NULL,
    cause VARCHAR(30),
    target_key VARCHAR(20),
    stated_value NUMERIC(12, 2),
    computed_value NUMERIC(12, 2),
    evidence TEXT,
    message TEXT NOT NULL,
    created_at TIMESTAMP(6),
    CONSTRAINT fk_recipe_extraction_discrepancy_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_extraction_discrepancy_recipe_ingredient
        FOREIGN KEY (recipe_ingredient_id) REFERENCES recipe_ingredients (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_recipe_extraction_discrepancy_recipe ON recipe_extraction_discrepancy (recipe_id);
