-- SPDX-License-Identifier: GPL-2.0-or-later
-- Retain the complete reconciliation note in form history and on subsequent prints.
ALTER TABLE formBPMH MODIFY COLUMN note MEDIUMTEXT NULL;
