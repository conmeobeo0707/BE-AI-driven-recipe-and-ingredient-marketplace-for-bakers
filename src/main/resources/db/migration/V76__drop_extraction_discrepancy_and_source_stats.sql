-- Both are replaced by recipe_video_extraction_job.quality (V75) and no longer read or written.
-- Run after the new code is deployed: the previous version still uses them.
DROP TABLE IF EXISTS recipe_extraction_discrepancy;
ALTER TABLE IF EXISTS recipe_video_extraction_job DROP COLUMN IF EXISTS source_stats;
