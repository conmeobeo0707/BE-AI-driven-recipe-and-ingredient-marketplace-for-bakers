ALTER TABLE media ADD COLUMN IF NOT EXISTS uploaded_by UUID;

CREATE INDEX IF NOT EXISTS idx_media_uploaded_by ON media (uploaded_by);
