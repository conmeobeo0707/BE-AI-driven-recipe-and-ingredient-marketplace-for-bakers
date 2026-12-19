-- Library of AI-generated baking action clips reused by recipe videos (one row per action code and camera angle),
-- and the stored video plan of a render that waits for its clips (status GENERATING_CLIPS).
-- Both are also created by Hibernate (ddl-auto=update), so the guards keep this safe on any database state.

CREATE TABLE IF NOT EXISTS video_action_clips (
    id            UUID PRIMARY KEY,
    action_code   VARCHAR(64)   NOT NULL,
    variant       INTEGER       NOT NULL,
    base_prompt   TEXT          NOT NULL,
    prompt        TEXT          NOT NULL,
    status        VARCHAR(16)   NOT NULL,
    generation_id VARCHAR(128),
    url           VARCHAR(2048),
    error_message VARCHAR(2000),
    attempts      INTEGER       NOT NULL DEFAULT 0,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_video_action_clips_code_variant UNIQUE (action_code, variant)
);
CREATE INDEX IF NOT EXISTS idx_video_action_clips_status ON video_action_clips (status);

ALTER TABLE IF EXISTS recipe_video_renders ADD COLUMN IF NOT EXISTS design_json TEXT;
