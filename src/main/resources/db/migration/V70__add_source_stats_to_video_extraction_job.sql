-- Source stats (share of values said/shown in the video, estimated by AI, derived or missing) of the recipe
-- a video extraction job created, as JSON. Null for jobs that finished before this column existed.
-- The table is created by Hibernate, so both guards keep this safe on any database state.

ALTER TABLE IF EXISTS recipe_video_extraction_job ADD COLUMN IF NOT EXISTS source_stats TEXT;
