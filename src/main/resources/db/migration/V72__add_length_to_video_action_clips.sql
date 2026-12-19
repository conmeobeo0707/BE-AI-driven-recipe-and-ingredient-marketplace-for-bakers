-- Each AI action clip is generated as long as the voice-over script asks (no longer a fixed 5 seconds).
-- NULL for clips made before: they were generated with app.video-clip.length-seconds.
-- Also created by Hibernate (ddl-auto=update), so the guard keeps this safe on any database state.

ALTER TABLE IF EXISTS video_action_clips ADD COLUMN IF NOT EXISTS length_seconds INTEGER;
