-- Quality (summary, warnings and sources) of the recipe a video extraction job created, as JSON. It replaces
-- source_stats, which is no longer read or written; V76 drops the old column.
-- Null for jobs that finished before this column existed. The index serves the lookup by recipe.
-- The table is created by Hibernate, so the guards keep this safe on any database state.

ALTER TABLE IF EXISTS recipe_video_extraction_job ADD COLUMN IF NOT EXISTS quality TEXT;

DO $$
BEGIN
    IF to_regclass('recipe_video_extraction_job') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS idx_recipe_video_extraction_job_recipe
            ON recipe_video_extraction_job (recipe_id);
    END IF;
END $$;
