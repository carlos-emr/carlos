-- Copyright (c) 2026 CARLOS Contributors
-- SPDX-License-Identifier: AGPL-3.0-or-later
--
-- For whom OLIS was asked: OntarioMD EMR OLIS 4.4, OLIS06.02 d), wants the requesting practitioner in every log
-- entry, beside the user who started the query. provider_no holds that user, and SYSTEM for an automatic download.
-- The new column holds the provider number of the practitioner or, when the clinic registered none, the licence
-- or facility that was sent to OLIS. It stays NULL in earlier entries: a log is not completed afterwards.
--
-- Plain idempotent MariaDB DDL only (no prepared or dynamic SQL).

ALTER TABLE `olis_transaction_log`
    ADD COLUMN IF NOT EXISTS `requesting_practitioner` VARCHAR(96) DEFAULT NULL;
