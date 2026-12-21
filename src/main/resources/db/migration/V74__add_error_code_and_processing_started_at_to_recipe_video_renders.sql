-- Why a recipe video FAILED (VideoRenderFailureCode name), so the app no longer compares English messages,
-- and when it was sent to Shotstack (PROCESSING), from which its time limit is counted.
-- Also created by Hibernate (ddl-auto=update), so the guards keep this safe on any database state.

ALTER TABLE recipe_video_renders ADD COLUMN IF NOT EXISTS error_code VARCHAR(64);
ALTER TABLE recipe_video_renders ADD COLUMN IF NOT EXISTS processing_started_at TIMESTAMP(6) WITH TIME ZONE;

-- Renders already PROCESSING get their full time limit from now, rather than failing at once.
UPDATE recipe_video_renders SET processing_started_at = NOW()
WHERE status = 'PROCESSING' AND processing_started_at IS NULL;

-- Older failures get a code too, so every FAILED render has one.
UPDATE recipe_video_renders SET error_code = CASE
        WHEN error_message = 'Cancelled by user' THEN 'CANCELLED_BY_USER'
        WHEN error_message = 'Planning was interrupted' THEN 'RENDER_INTERRUPTED'
        WHEN error_message = 'Too many videos are being prepared' THEN 'RENDER_QUEUE_FULL'
        WHEN error_message LIKE 'AI viết kịch bản%' THEN 'SCRIPT_GENERATION_FAILED'
        WHEN error_message LIKE 'Shotstack không đủ credit%' THEN 'RENDER_CREDIT_EXHAUSTED'
        ELSE 'RENDER_FAILED'
    END
WHERE status = 'FAILED' AND error_code IS NULL;
