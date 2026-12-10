-- Vegetarian (lacto-ovo: eggs and milk allowed) recipes. Staff tag each catalog ingredient;
-- a recipe is vegetarian only when every ingredient is VEGETARIAN, so recipes need no column.
-- New and AI-generated ingredients start as UNKNOWN and never count as vegetarian until tagged.

ALTER TABLE ingredients
    ADD COLUMN IF NOT EXISTS vegetarian_status VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN';

ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS diet_preference VARCHAR(30) NOT NULL DEFAULT 'NONE';

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_ingredients_vegetarian_status') THEN
        ALTER TABLE ingredients ADD CONSTRAINT ck_ingredients_vegetarian_status
            CHECK (vegetarian_status IN ('VEGETARIAN', 'NON_VEGETARIAN', 'UNKNOWN'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_customers_diet_preference') THEN
        ALTER TABLE customers ADD CONSTRAINT ck_customers_diet_preference
            CHECK (diet_preference IN ('NONE', 'LACTO_OVO_VEGETARIAN'));
    END IF;
END $$;
