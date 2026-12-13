-- An ordinary delete remains reversible. A PUT predecessor keeps its historical
-- attachments and must never be restored as another current instance.
ALTER TABLE eform_data ADD COLUMN IF NOT EXISTS replaced_by_fdid INT NULL DEFAULT NULL;
