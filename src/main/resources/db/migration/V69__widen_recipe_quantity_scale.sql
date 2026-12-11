-- Step quantities are now converted into the recipe line's unit (5 g -> 0.005 kg), so keep 3 decimals.
-- Both tables change together: the sum of step quantities is compared with == against the recipe quantity.

ALTER TABLE recipe_ingredients      ALTER COLUMN quantity TYPE numeric(12,3);
ALTER TABLE recipe_step_ingredients ALTER COLUMN quantity TYPE numeric(12,3);
