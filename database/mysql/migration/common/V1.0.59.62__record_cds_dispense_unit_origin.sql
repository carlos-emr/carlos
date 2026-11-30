-- SPDX-License-Identifier: GPL-2.0-or-later
-- Existing records keep their original unit strings and unknown source.
ALTER TABLE drugs ADD COLUMN IF NOT EXISTS cds_dispense_unit_copied BOOLEAN NULL DEFAULT NULL;
