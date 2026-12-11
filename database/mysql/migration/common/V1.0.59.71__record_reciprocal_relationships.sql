-- SPDX-License-Identifier: GPL-2.0-or-later
-- A reciprocal pair shares one identifier. An explicitly independent row uses
-- 'unpaired'. Leave historical rows NULL because their origin is unknown.
-- INVISIBLE preserves existing SELECT * reports and positional INSERTs.
ALTER TABLE relationships ADD COLUMN IF NOT EXISTS reciprocal_pair_id VARCHAR(36) DEFAULT NULL INVISIBLE;
