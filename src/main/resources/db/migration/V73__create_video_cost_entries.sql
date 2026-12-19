-- Shotstack credits spent per recipe video (voice, clips, render), for the baker dashboard.
-- No foreign keys: the credits stay counted when the recipe, render or user is deleted.
-- Also created by Hibernate (ddl-auto=update), so the guards keep this safe on any database state.

CREATE TABLE IF NOT EXISTS video_cost_entries (
    id           UUID PRIMARY KEY,
    type         VARCHAR(16)  NOT NULL,
    credits      NUMERIC(12, 4),
    reference    VARCHAR(255) NOT NULL UNIQUE,
    render_id    UUID,
    recipe_id    UUID,
    recipe_title VARCHAR(500),
    user_id      UUID,
    created_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_video_cost_entries_created_at ON video_cost_entries (created_at);
CREATE INDEX IF NOT EXISTS idx_video_cost_entries_render_id ON video_cost_entries (render_id);
