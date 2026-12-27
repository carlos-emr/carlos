# `bc/` — British Columbia migrations

The frozen British Columbia slice of the V1 genesis baseline:
- `V1.0.1__bc_schema.sql` — BC-only tables (structure)
- `V1.0.2__bc_data.sql` — BC reference data (full: shared + BC rows, incl. billing/specialist/pharmacy catalogs)

Forward deltas (not part of the frozen baseline):
- `V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql` — restored live BC legacy tables/reference data and corrected reporting grants
- `V1.0.19__bc_billingmaster_indexes.sql` — `billingmaster` indexes for the BC billing DAO query shapes (see `docs/database-index-review-2026-09-04.md`)
- `V1.0.59.70__seed_bc_billing_reference_data.sql` — the billing reference lists `V1.0.6` created empty (#6997): claim status and bill types, MSP start-time codes, service code conditions, CDM service codes, age rules, and the Teleplan adjustment and explanatory codes. Rows are the legacy BC build's; an entry a clinic already holds is left as it is. Checked by `scripts/test-bc-billing-reference-migration.py`
- `V1.0.59.109__widen_birth_types_of_antenatal_2003.sql` — `formBCAR.pg1_deliType1` to `pg1_deliType5` from 15 to 30 characters, because the form's own list has a choice of 27 (COR-177). A choice that was cut before stays cut
- `V1.0.59.113__preserve_bc_rourke_2009_history.sql` — adds 288 nullable BC answer columns to the standard 1,227-column `formRourke2009` table
- `V1.0.59.124__preserve_bc_history_payment_amount.sql` — widens `billing_history.amount_received` to `VARCHAR(10)` so BC debits and refunds keep their cents beside the minus sign
- `V1.0.59.126__grant_system_provider_ticklers.sql` — the tickler right of the system provider `-1`, which the chronic-disease reminders (`CDM_ALERTS`) run as

Applied together with `common/` for a BC install (`flyway.locations=filesystem:.../migration/common,filesystem:.../migration/bc` (see `flyway.conf` for the real paths)). New BC-only
changes go here as `V1.0.N__short_description.sql` (sequential, next free version number). The
version line is global across every location. See [the migration inventory](../README.md) for the highest assigned migration and the next unallocated version.
Numbers used only by Ontario are still taken — see
`../README.md` for migration ordering, and why numbers at or below the global high-water
mark must never be reused.
