-- When a video extraction job started running, so its time limit no longer counts the time it waited in the queue.
-- Null for jobs that have not started, or that started before this column existed.
-- The table is created by Hibernate, so both guards keep this safe on any database state.

ALTER TABLE IF EXISTS recipe_video_extraction_job ADD COLUMN IF NOT EXISTS started_at TIMESTAMP(6);
