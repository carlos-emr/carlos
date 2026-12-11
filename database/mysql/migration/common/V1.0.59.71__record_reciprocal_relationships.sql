-- SPDX-License-Identifier: GPL-2.0-or-later
-- A reciprocal pair shares one token. An explicitly independent row uses
-- 'unpaired'. Leave historical rows NULL because their origin is unknown.
ALTER TABLE relationships ADD COLUMN IF NOT EXISTS reciprocal_token VARCHAR(36) DEFAULT NULL;
