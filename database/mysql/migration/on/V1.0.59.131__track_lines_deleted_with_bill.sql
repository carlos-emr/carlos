-- Copyright (c) 2026 CARLOS Contributors
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- An item removed separately must stay deleted if its bill is reopened.
-- Do not guess the origin of pre-existing deleted lines.
ALTER TABLE `billing_on_item`
    ADD COLUMN IF NOT EXISTS `status_before_bill_delete` CHAR(1) DEFAULT NULL;
