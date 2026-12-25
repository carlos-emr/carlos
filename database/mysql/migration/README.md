# CARLOS Flyway migrations (`database/mysql/migration/`)

Use `sudo carlos-ctl db-migrate` with the installed WAR for the complete migration chain.
Flyway reads the SQL under this directory and the compiled Java migrations under
`src/main/java/db/migration` from the same classpath locations. A filesystem scan of
the SQL directory alone skips phone conversion. See `pruned-tables.txt` for removed tables.

## Layout (Flyway-native: shared + per-province locations)

```text
migration/
  flyway.conf                     # non-secret defaults (locations, baseline); creds passed at run time
  pruned-tables.txt               # dead tables excluded from the baseline (removed-module cruft)
  common/  V1__baseline_schema.sql          # province-neutral tables (structure)
           V1.0.3__performance_indexes.sql  # forward delta: shared performance indexes
           V1.0.5__restore_live_legacy_common_tables.sql
           V1.0.7__restore_phcp_diagnosis_groups.sql
           V1.0.8__expand_appointment_type_location.sql
           V1.0.9__remove_carlosdoc_schedule_group_denial.sql
           V1.0.10__seed_default_measurement_groups.sql
           V1.0.13__fix_phcp_diagnosis_group_backfill_collation.sql
           V1.0.14__widen_faxes_jobid_to_bigint.sql
           V1.0.15__add_faxes_direction.sql
           V1.0.16__add_faxes_jobid_index.sql
           V1.0.17__enable_digital_signatures_by_default.sql
           V1.0.18__performance_indexes_2.sql  # forward delta: second DAO-justified index pass
           V1.0.20__widen_fax_destination_for_international_numbers.sql
           V1.0.21__serialize_missing_lab_routing_creation.sql
           V1.0.22__add_lab_routing_lock_audit_columns.sql
           V1.0.23.1__widen_email_config.sql
           V1.0.29__rename_placeholder_demo_clinic.sql
           V1.0.30__add_ocean_setting.sql
           V1.0.32__add_nrtf_tuning_fork_measurement_type.sql
           V1.0.33__aacp_provided_revised_reviewed_validation.sql
           V1.0.36__serialize_messenger_membership_changes.sql
           V1.0.39__track_automatic_mrp_routing.sql
           V1.0.40__widen_lab_labels.sql
           V1.0.41__rtl_provider_stamp_fields.sql
           V1.0.42__tickler_docs.sql
           V1.0.43__consultation_eform_lab_sources.sql
           V1.0.45__consultation_request_indexes.sql
           V1.0.46__field_note_report_privilege.sql
           V1.0.47__align_measurements_deleted_columns.sql
           V1.0.52__enforce_provider_signature_identity.sql
           V1.0.53__decode_diagnostic_description_apostrophes.sql
           V1.0.54__allow_dashboard_exclusion_history.sql
           V1.0.55__preserve_remittance_health_number_version.sql
           V1.0.57__preserve_rourke2020_immunization_notes.sql
           V1.0.58__preserve_on_behalf_lab_filing_comments.sql
           V1.0.59__archive_security_mfa_setting.sql
           V1.0.59.2__remove_patient_encounter_worksheet.sql
           V1.0.59.5__preserve_full_appointment_names.sql
           V1.0.59.6__align_clinical_text_and_status_collations.sql
           V1.0.59.7__reconcile_managed_performance_indexes.sql
           V1.0.59.8__widen_messagetbl_pdfattachment.sql
           V1.0.59.8.1__cds_import_ledger.sql
           V1.0.59.9__cds_upload_sessions.sql
           V1.0.59.10__cds_laboratory_results.sql
           V1.0.59.11__cds_contact_care_capacity.sql
           V1.0.59.12__cds_preflight_identity.sql
           V1.0.59.13__cds_import_review_history.sql
           V1.0.59.14__cds_native_preparation.sql
           V1.0.59.15__cds_file_verification_epoch.sql
           V1.0.59.16__cds_provider_lookup_indexes.sql
           V1.0.59.17__cds_review_source_provenance.sql
           V1.0.59.18__cds_medication_projection_safety.sql
           V1.0.59.19__cds_held_patient_lookup.sql
           V1.0.59.20__cds_identity_authority.sql
           V1.0.59.21__cds_note_unknown_observation_and_import_permission.sql
           V1.0.59.22__cds_alphanumeric_prevention_creator.sql
           V1.0.59.23__cds_report_content_precision.sql
           V1.0.59.24__cds_durable_resume_intent.sql
           V1.0.59.25__cds_review_kind_capacity.sql
           V1.0.59.26__cds_measurements_deleted_capacity.sql
           V1.0.59.27__preserve_oscar19_text_capacity.sql
           V1.0.59.30__one_live_consent_per_type.sql
           V1.0.59.32__preserve_native_archive_capacity.sql
           V1.0.59.33__audit_imported_billing_filenames.sql
           V1.0.59.34__preserve_unassigned_digital_signatures.sql
           V1.0.59.35__freeze_imported_signature_ownership.sql
           V1.0.59.37__rx_favorite_groups.sql
           V1.0.59.38__rx_submission_receipts.sql
           V1.0.59.39__rx_original_versions.sql
           V1.0.59.40__cds_native_field_baselines.sql
           V1.0.59.41__cds_export_ledger.sql
           V1.0.59.42__cds_export_artifact_attempts.sql
           V1.0.59.43__seed_admin_cds_import_permission.sql
           V1.0.59.44__index_cds_hrm_patient_scope.sql
           V1.0.59.45__cds_export_held_patients.sql
           V1.0.59.46__index_measurements_deleted_owners.sql
           V1.0.59.47__index_cds_laboratory_result_native_lab.sql
           V1.0.59.48__index_cds_import_unit_patient_id.sql
           V1.0.59.49__cds_export_attempt_checkpoint.sql
           V1.0.59.50.1__index_historical_roster_provider_period.sql
           V1.0.59.50.2__ensure_historical_roster_lookup.sql
           V1.0.59.56__preserve_medication_archive_history.sql
           V1.0.59.57__widen_bpmh_medication_history.sql
           V1.0.59.58__record_medication_components.sql
           V1.0.59.59__widen_medication_favorites.sql
           V1.0.59.60__widen_bpmh_note.sql
           V1.0.59.61__widen_prescription_method.sql
           V1.0.59.62__queue_lab_measurement_filing.sql
           V1.0.59.63__widen_oscar_lab_fields.sql
           V1.0.59.65__finish_oscar_text_widening.sql
           V1.0.59.67__index_scratch_pad_provider_history.sql
           V1.0.59.69__record_teleplan_practitioners.sql
           V1.0.59.71__phone_number_columns_and_archive.sql
           V1.0.59.71.1__complete_adopted_phone_columns.sql
           V1_0_59_72__Convert_phone_numbers.java  # compiled into db/migration/common
           V1.0.59.73__record_eform_replacements.sql
           V1.0.59.74__record_reciprocal_relationships.sql
           V1.0.59.75__default_patient_program.sql
           V1.0.59.76__preserve_legacy_form_patient_details.sql
           V1.0.59.77__chartspace_layout.sql
           V1.0.59.78__clinic_messages_and_issue_editor_rbac.sql
           V1.0.59.79__migrate_facility_flags_to_system_preferences.sql
           V1.0.59.80__add_clinical_programs.sql
           V1.0.59.81__fix_hibernate_schema_drift.sql
           V1.0.59.82__account_mfa_attempts.sql
           V1.0.59.83__appointment_search.sql
           V1.0.60__portal_booking_prompt_security_object.sql
           V1.0.61__portal_booking_offer.sql
           # Develop-only migrations, in develop's order, above the release line's V1.0.59.7. All were
           # renumbered at the 2026.08.0-alpha19 forward merge; "was" names develop's earlier number.
           V1.0.66__add_email_consent_audit.sql  # was V1.0.24
           V1.0.67__add_sms_system_of_record.sql  # was V1.0.25
           V1.0.68__widen_email_config_for_encrypted_credentials.sql  # was V1.0.26
           V1.0.69__prepare_outbound_email_archive_reference_engines.sql  # was V1.0.27
           V1.0.70__outbound_email_archive.sql  # was V1.0.28
           V1.0.71__add_sms_security_objects.sql  # was V1.0.31
           V1.0.72__add_sms_consent.sql  # was V1.0.32
           V1.0.73__patient_portal_security_objects.sql  # was V1.0.41
           V1.0.74__portal_email_delivery.sql  # was V1.0.42
           V1.0.75__patient_portal_invite_delivery.sql  # was V1.0.43 (#3856), then V1.0.58 (#4440)
           V1.0.76__activate_sms_consent.sql  # was V1.0.54
           V1.0.77__one_live_consent_per_type.sql  # was V1.0.33 (#3917), then V1.0.57 (#4382)
           V1.0.78__add_sms_config.sql  # was V1.0.59 (#3927)
           V1.0.79__add_email_log_footer.sql
           V1.0.80__email_front_desk_default.sql
           V1.0.81__appointment_location_list.sql  # appointment Location List (#3982)
           V1.0.82__hide_consent_live_demographic_projection.sql
           V1.0.85__mycarlos_accepted_device_approval.sql  # myCARLOS accepted device approval
           V1.0.86__mycarlos_sender_outbox.sql  # myCARLOS durable document delivery outbox
           V1.0.87__mycarlos_device_approval_code.sql  # myCARLOS clinic code device approval
           V1.0.88__appointment_reminder.sql  # appointment email reminders (#5887)
           V1.0.92__portal_booking_offer_visit_mode.sql  # portal offered-time visit mode (#3850), was V1.0.85
           V1.0.101__sms_reminder_expiry.sql  # a text's send deadline (#884)
           V1.0.104__mycarlos_sending_stopped_events.sql  # myCARLOS patient stop/resume delivery events
           V1.0.106__reviewed_chart_update_receipts.sql  # AI chart update receipts
           V1.0.107__reading_aid_approval.sql  # AI reading aid approvals
           V1.0.108__portal_payment_request.sql  # portal payment requests (#6430), was V1.0.105
           V1.0.109__mycarlos_portal_device_removal.sql  # myCARLOS device removed in the portal, was V1.0.102
           V1.0.110__mycarlos_send_upload_requests.sql  # myCarlos send: the clinic's upload requests, was V1.0.99
           V1.0.111__mycarlos_send_any_time_and_states.sql  # myCarlos send: switches, send states, collected answers, was V1.0.100
           V1.0.112__mycarlos_upload_request_closed_cursor.sql  # myCarlos send: closed-request cursor, was V1.0.102
  on/      V1.0.1__on_schema.sql            # Ontario-only tables (structure)
           V1.0.2__on_data.sql              # Ontario reference data (rows)
           V1.0.4__on_performance_indexes.sql
           V1.0.6__restore_reporting_privilege.sql
           V1.0.11__billing_filename_unique_indexes.sql
           V1.0.12__portable_billing_filename_unique_indexes.sql
           V1.0.23__activate_legacy_consultation_services.sql
           V1.0.34__add_oma_uninsured_service_fees.sql
           V1.0.56__preserve_claim_item_explanations.sql
           V1.0.59.28__preserve_oscar19_text_capacity.sql
           V1.0.59.50.3__index_ohip_billing_file_owners.sql
           V1.0.59.64__widen_oscar_billing_fields.sql
           V1.0.83__oneid_identity_and_gateway_foundation.sql  # Ontario ONE ID & ONE Access Gateway foundation
           V1.0.84__dhdr_integration.sql  # Ontario DHDR integration (#3983)
  bc/      V1.0.1__bc_schema.sql            # British Columbia-only tables (structure)
           V1.0.2__bc_data.sql              # British Columbia reference data (rows)
           V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql
           V1.0.19__bc_billingmaster_indexes.sql
           V1.0.59.3__restore_wcb_reference_codes.sql
           V1.0.59.4__offer_current_bc_antenatal_record.sql
           V1.0.59.29__preserve_oscar19_text_capacity.sql
           V1.0.59.31__restore_bcar2007_urine_culture_text.sql
           V1.0.59.36__preserve_bc_history_amount.sql
           V1.0.59.70__seed_bc_billing_reference_data.sql
           V1.0.59.84__align_wcb_provider_no.sql
```

The **genesis baseline** is `V1` + the province `V1.0.1`/`V1.0.2` files (frozen). Everything from
`V1.0.3` onward is a forward delta. The highest version on `develop` is `common/V1.0.112`
(the myCarlos closed-request cursor), following the myCarlos send migrations in `V1.0.110` and `V1.0.111`
(numbered `V1.0.102`, `V1.0.99` and `V1.0.100` until they merged), myCARLOS portal device removal in
`V1.0.109` (`V1.0.102` until it merged) and portal payment requests in `V1.0.108`.
Use `V1.0.113` or higher for new migrations in any location. Versions `V1.0.89`–`V1.0.91`,
`V1.0.93`–`V1.0.100`, `V1.0.102`–`V1.0.103` and `V1.0.105` were left for open pull requests.
Renumber pending migrations below the current maximum, including those in #4136 and #4487,
before merging them into `develop`.

Release migrations through `bc/V1.0.59.84` keep their original numbers and are marked as forward merges where needed.
Flyway applies pending migrations in version order. With outOfOrder disabled, a lower version merged after an applied higher version is skipped. `develop` already uses
`V1.0.60` and above, so this release line stays below its floor (`scripts/flyway-released-migrations.txt`):
`common/V1.0.59.2` is #5089's, the two BC migrations of #5062 and #5051 are `V1.0.59.3` and `V1.0.59.4`,
#5067's appointment-name migration follows them at `common/V1.0.59.5`,
and the collation/index corrections occupy `common/V1.0.59.6` and `common/V1.0.59.7`.
The Messenger's PDF attachment column widening (#5444) is `common/V1.0.59.8`.
The CDS import migrations occupy `V1.0.59.8.1` and `V1.0.59.9`–`V1.0.59.26`.
OSCAR 19 text capacities are preserved by common `V1.0.59.27`, Ontario `V1.0.59.28`, and BC `V1.0.59.29` plus `V1.0.59.31` for the BCAR 2007 urine-culture field; common `V1.0.59.30` enforces the audited Consent history rule, and common `V1.0.59.32` keeps native archive text capacities and update timestamps aligned with the live fields (issue #5503).
The CDS export migrations occupy `common/V1.0.59.40`–`V1.0.59.50`.
Historical roster queries use the provider and roster-date index in `common/V1.0.59.50.1` (#5877).
The medication archive, BPMH history, medication components, favourites, BPMH note and prescription method changes in PR #6424 use `V1.0.59.56` through `V1.0.59.61`.
Recovery of lab measurement filing uses `V1.0.59.62`. Beta 11 widens OSCAR lab and Ontario billing fields in
`V1.0.59.63` through `V1.0.59.65`, and indexes scratch-pad provider history in `V1.0.59.67` (#6959).
`V1.0.59.67` merged into this branch before `V1.0.59.63`–`V1.0.59.65` arrived from `main`, so a database
built from a `release/2026.08` snapshot of that interval has run `V1.0.59.67` and refuses the three
widenings. Rebuild such a database from a published release; do not enable `outOfOrder` for it. Published
releases are unaffected: `2026.08.0-beta10` stops at `V1.0.59.62`. `V1.0.59.66` is an intentional gap.
Teleplan file ownership uses `V1.0.59.69` (PR #6960); `V1.0.59.68` stays reserved for PR #6291's MCEDT
credential storage. The BC billing reference lists (#6997) are seeded by `bc/V1.0.59.70`: eight lists
that `bc/V1.0.6` created empty get the rows of the legacy BC build, added only where a clinic does not
already hold the entry. The OSCAR 19 import rules those tables `replace_seed`, so an imported clinic keeps
exactly its own lists (`scripts/migration/o19/overrides_schema.py`). Phone and fax numbers (#7148) take
`common/V1.0.59.71`: it widens the contact columns, the history copies and the form records filled from
a contact field, and creates `phone_number_original`, the archive of the values the conversion meets.
`V1.0.59.71.1` handles adopted columns and widens the archive detail. The Java migration
`V1.0.59.72` runs once on existing data. Flyway records its type as `JDBC`. The eForm revision
link in `V1.0.59.73` records the replacement instance on an eForm retired by PUT. Existing
rows retain a null replacement, so ordinary deletions remain reversible. Reciprocal relationship provenance
uses `V1.0.59.74`. Its invisible `reciprocal_pair_id` column preserves the column list for
wildcard reports and positional inserts. `V1.0.59.75` adds the CARLOS program index and
defaults patients to program 0. `V1.0.59.76` widens the name fields on the Annual, Annual V2,
MMSE, Perimenopausal and Immunization/Allergy forms to hold both chart names. It also makes
room for the complete localized age on the four forms that store it. It leaves existing
values and wider fields unchanged. ChartSpace (#4349) follows at `common/V1.0.59.77`
(originally `V1.0.83` on `develop`). Site-aware Clinic Messages and Issue Editor RBAC follow at
`common/V1.0.59.78`, migrated Clinic Settings in `SystemPreferences` at `common/V1.0.59.79`,
and Clinical Programs & Waitlist tables and RBAC at `common/V1.0.59.80`. Issue #6912 adds `AppointmentSearch`
and aligns the provider IDs in `billing_preferences` and `program_functional_user` at
`common/V1.0.59.81` and in `wcb` at `bc/V1.0.59.84`. Account-level MFA attempt tracking
uses `common/V1.0.59.82`. The idempotent booking configuration migration at
`common/V1.0.59.83` leaves the existing `AppointmentSearch` table intact.
The next available version on `release/2026.08` is `V1.0.59.85`. Reserve this range for release migrations.

For these provider ID conversions, review any values longer than six characters before upgrading.
The migration stops and reports an example if a value will not fit. It restores leading zeros
only for a unique, nonzero numeric match. Review zero and ambiguous references manually.
For example, MariaDB stores both `4E2` and `00400` as the integer `400`. If both providers
exist, the migration leaves the reference as `400` for manual reconciliation.

Verify a backup before upgrading. Keep the service stopped if the conversion fails.
Check `sudo carlos-ctl db-info`, fix the cause and confirm that only the failed
`1.0.59.72` needs repair. Then run `sudo carlos-ctl db-repair`, `sudo carlos-ctl db-migrate`
and `sudo carlos-ctl db-validate` before starting the service. Never use repair to
accept a changed checksum. A later data restore can put legacy values back after
Flyway has recorded success. Use `sudo carlos-ctl phone-convert --dry-run` to review
counts, then `sudo carlos-ctl phone-convert` with the service stopped.

Rebuild disposable databases that applied the unpublished ChartSpace migration at
`1.0.59.71` before testing this release. That version now belongs to the phone migration.

`release/2026.08` and this line allocated versions independently. The 2026.08.0-alpha19 forward merge
brought the release line's migrations (through `common/V1.0.59.7`) here. The release files are published in
a tag, so their numbers and checksums are frozen. Every migration that existed only on this line was
renumbered to `V1.0.66`–`V1.0.78`, in this line's order (see the listing above). Two reasons:

- Some of this line's numbers had been used by the release line for different files.
- A database upgraded through `release/2026.08` has run `V1.0.56`, and Flyway (no `outOfOrder`)
  would never apply this line's `V1.0.24`–`V1.0.28` and `V1.0.31` there. Startup validation rejects
  such ignored migrations, so the upgrade would refuse to start.

Renumbering only the low ones was not enough. `V1.0.72` (SMS consent type) alters the
`sms_transaction` table that `V1.0.67` creates, and `V1.0.76` rewords the consent type that `V1.0.72`
seeds, so the whole chain moved together. No release migration depends on one of this line's. The
release `emailConfig` widening (`V1.0.23.1`) still runs before this line's (`V1.0.68`).

Each rename is byte-identical, so comments inside the files still cite the old numbers. The one
content change: `V1.0.67` now creates its two tables `IF NOT EXISTS`. The devcontainer re-runs every
migration that touches the security tables after loading the demo data
(`reapply_security_migrations.sh`), and `V1.0.67` seeds `_msgSMS`, so it must survive a second run.

A scratch or staging schema that ran the old migration numbers with Flyway before the alpha19
forward merge fails validation and must be rebuilt. The devcontainer initializes its database
directly from the migration SQL without recording Flyway history.

PR #3996's unpublished attachment migrations were renumbered from V1.0.37/V1.0.38 to
V1.0.42/V1.0.43 so databases already running release migrations through V1.0.41 apply them.
Gaps in the sequence are intentional: they are numbers once claimed by pull requests that were
renumbered or not merged. Apply the present migrations in version order;
do not enable `outOfOrder` to fill gaps. The version line is global:
the shared `common/` line is in EVERY database's path, and on an **already-migrated database**
Flyway (no `outOfOrder`) never applies a new migration numbered below the highest it has already
run — `V1.0.112` on both BC and Ontario. A hypothetical new `bc/V1.0.11` would
apply fine on a fresh install (version order places it before `common/V1.0.81`) but would silently
never run on existing BC databases and would fail `flyway validate` there — so never number a new
migration at or below the global high-water mark, even if that number was only ever used under the
other province. Check every active branch inventory (release and develop) before allocating a
version, never renumber a published migration, and do not silently enable out-of-order migration
during promotion. See [the release process](../../../docs/release-process.md) for branch promotion
rules.

### Rebuild pre-merge develop databases

The beta10 forward merge brings the `V1.0.59.50.1`–`V1.0.59.62` deltas into
`develop` at their release versions. Fresh installs and upgrades from the
published beta9 release pass Flyway validation in Ontario and BC.

The beta11 forward merge brings `V1.0.59.63`–`V1.0.59.70` the same way. A database
migrated on `develop` before that merge (`292c78536b` or earlier) has already
applied `V1.0.86`, so it refuses them too and needs the same rebuild.

The 2026.08 back-merge adds the release migrations from `V1.0.59.71` through
`V1.0.59.84`. A pre-merge `develop` database that already applied higher
versions, including `V1.0.101` through `V1.0.108`, also needs the rebuild below.

When updating an existing install from the pre-merge `develop` snapshot
(`736076a522c`), rebuild its database from the combined chain. Those Ontario
and BC schemas have already applied `V1.0.83` and `V1.0.82`, respectively, so
Flyway rejects the incoming lower versions. Back up any data you need before
rebuilding and keep the old dump for selective data recovery. Restoring the
whole database would restore the incompatible Flyway history.

- For a devcontainer, [rebuild the database image and replace the local database volume](../../../.devcontainer/README.md#database-volume-management).
- For a packaged `develop` snapshot, stop CARLOS and configure a fresh database
  for the correct province. Run `sudo carlos-ctl db-migrate` followed by
  `sudo carlos-ctl db-validate` before restarting CARLOS.

This rebuild applies only to pre-merge `develop` databases. Keep the release
migration versions and checksums and leave Flyway's ordering and validation
settings in place.

### Provider signature identity repair (V1.0.52)

Stop all application nodes and take a database backup before upgrade. The migration
copies signatures into a temporary table with a unique provider key before changing
`providerExt`. Exact byte-for-byte duplicates for an assigned provider collapse;
distinct text for that provider, including case, trailing-space
or a NULL versus text value, produces a duplicate-key failure with the source untouched.
Confirm the intended text with the affected provider and resolve the conflicting rows
from the backup; do not pick an arbitrary signature.
The same duplicate-key failure, with the source untouched, also occurs when two provider
numbers differ in bytes but compare equal under the column collation (for example `T099`,
`t099` and `T099 `), even when their signatures match. The rows are not merged, because they
may belong to different providers. Compare each value byte for byte with the provider record,
for example `SELECT provider_no FROM provider WHERE BINARY provider_no = BINARY '<value>'`; a plain
comparison uses the same collation and would match every variant. In the shipped schema
`provider.provider_no` is the primary key under that same collation, so at most one variant can
match a provider byte for byte. Keep that row, correct the others to the exact provider number
or remove them, and then retry; if their signatures then differ, resolve them as a conflicting
signature above. If no variant matches, find the intended provider with the site before
changing anything. If several variants match distinct provider records, the site's `provider`
table uses a collation that distinguishes them while `providerExt` does not, so those
providers cannot share this identity rule as installed: stop and resolve the schema mismatch
with the site rather than editing rows. For the DEB deployment, inspect
`sudo carlos-ctl db-info` and the migration error. Once the data conflict is resolved and
all published migration files are unchanged, run `sudo carlos-ctl db-repair`, then
`sudo carlos-ctl db-migrate` and `sudo carlos-ctl db-validate`. Do not use repair to accept
a checksum mismatch or conceal an unrelated migration failure. Successful application preserves signature text
and enforces one row per non-NULL provider identifier, matching the Hibernate entity ID.
Every legacy unassigned NULL-provider row is preserved, including identical rows
and rows with a NULL signature. These rows are outside the provider identity rule.

The repair rewrites rows through `provider_no` and `signature` only. If an adopted
`providerExt` has any other column, the migration stops before changing anything with an
unknown-column error naming `providerExt_has_unexpected_columns_resolve_before_signature_repair`.
Values in such a column would otherwise be replaced by defaults. MySQL's invisible generated
`my_row_id` primary key carries no data and is not counted. Decide with the site whether
the extra column is still needed, move or drop it from a backed-up database, and then use the
same repair-and-retry steps.

The final step names its unique index `providerExt_provider_no_uq`. If an adopted
`providerExt` already has an index with that name that is not a full-column unique index on
`provider_no` alone, the migration stops before changing anything with an unknown-column error
naming `providerExt_provider_no_uq_name_taken_resolve_before_signature_repair`. Otherwise the
index creation would fail only after the repaired rows were committed. Rename or drop that site
index on a backed-up database, then use the same repair-and-retry steps.

The executable isolated-database regression is
`python3 scripts/test-provider-signature-migration.py` from the repository root, using a
disposable local MariaDB/MySQL server and a CREATE/DROP DATABASE-capable account. The
client reads its usual option file or `MYSQL_PWD`; `MYSQL_HOST` must be local and
`MYSQL_USER` defaults to root. The test removes only its randomly named databases.
Both province CI jobs run it before their full Flyway migration/upgrade checks.

**Provider signature identity numbered `V1.0.52` (release 2026.08).** `V1.0.31` was reserved
for PR #3694, but `V1.0.32`–`V1.0.34` and `V1.0.36` merged first, so databases on this line may
already have run past `V1.0.31` and Flyway (no `outOfOrder`) would never apply it there. Per the
rule above, PR #3694 was renumbered above the high-water mark, first to `V1.0.40` and then to
`V1.0.44` after release 2026.08 shipped `V1.0.40`–`V1.0.43`. Release 2026.08 then merged
`common/V1.0.45` (consultation request indexes, #3976) and `common/V1.0.46` (field-note report
privilege), so databases on this line may already have run past `V1.0.44`. With `V1.0.47`–`V1.0.51`
then claimed by open pull requests (`V1.0.47` has since merged), PR #3694 now uses `V1.0.52`.
`V1.0.31` and `V1.0.44`, like the other gaps, stay unused.

A database applies **`common` + exactly one province** location, selected by `flyway.locations`:

| Target | locations |
|---|---|
| Ontario | `common, on` |
| British Columbia | `common, bc` |

Versions order globally across the selected locations: `V1` (common schema) → `V1.0.1` (province
schema) → `V1.0.2` (province data). Because a run only ever combines `common` + one province, the two
provinces' `V1.0.x` files never collide. The province data file carries the full reference rows
(shared + province). Later forward migrations restore live lookup/reference tables, ICD-10 data,
performance indexes, and corrected reporting grants that were missing from the first generated
baseline.

Demo/patient data is **not** in this baseline — it belongs in a dev-only `demo` location (see
`docs/database-schema-management.md`).

## Conventions

- **New schema changes** are Flyway migrations named `V1.0.N__short_description.sql` (sequential, next free number) in
  `common/` (shared) or `on/`/`bc/` (province-specific). Never edit any versioned migration after it
  ships in a release tag: Flyway records its checksum, so corrections must use a new forward migration.
  Never add to `../updates/` (frozen — see `../updates/README.md`).
- **The `V1` baseline is COMPLETE and frozen** (schema + required reference data): it is the genesis
  of the CARLOS schema. It was captured once (demo-free, dead-pruned per `pruned-tables.txt`) at the
  Flyway cutover; the legacy `createdatabase_*.sh` / `oscarinit*` / `oscardata*` build it replaced has
  been retired (recoverable from git history). Do not regenerate it — evolve the schema forward.
- **drugref2 is a separate database** — not managed here (keeps `../development-drugref.sql` + `../drugref/*.sql`).

## MariaDB CLI recovery for V1.0.7

Flyway/JDBC runs negotiate a compatible connection collation, and the development bootstrap pins
one before applying forward migrations. A manual `mysql`/`mariadb` run through `carlos-ctl db`,
however, may use `utf8mb4_uca1400_ai_ci` on MariaDB 11.4 or newer. In that session V1.0.7 can stop
with `ERROR 1267 (Illegal mix of collations)` after its DDL and before its guarded backfill inserts.

If that happens, rerun V1.0.7 with the compatible collation established in the **same client
session**:

```bash
{
  printf '%s\n' 'SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;'
  cat common/V1.0.7__restore_phcp_diagnosis_groups.sql
} | sudo EMR_HOME=/usr/local/emr carlos-ctl db oscar
```

Run this from `database/mysql/migration/`, then continue with V1.0.8 through V1.0.13 in global
version order. V1.0.7 is safe to rerun: its DDL is repeatable and both inserts exclude rows already
present. A separate `SET NAMES` invocation does **not** work because the setting ends with that
client process. Do not add `--force`; continuing after an unrelated SQL error could leave the
schema in an unknown state.

V1.0.13 is an idempotent no-op after the pinned V1.0.7 rerun. It also fills the missing rows when
an operator previously bypassed the V1.0.7 error and continued directly to later migrations.
Automatic protection in the deployment CLI is tracked in
[carlos-podman #17](https://github.com/carlos-emr/carlos-podman/issues/17).

## Evolving the schema

Add a forward migration under the right location — `common/` for shared changes, `on/`/`bc/` for
province-specific ones — named `V1.0.N__short_description.sql` (next free number), and make it idempotent. A
fresh `flyway migrate` applies `V1` then your delta; existing databases apply only the new delta.
See `docs/database-schema-management.md` for the model and CI verification (`db-schema-verify.yml`).

Messenger membership coordination (PR #3986, issue #3964) adds
`common/V1.0.36__serialize_messenger_membership_changes.sql`. Automatic MRP routing adds
`common/V1.0.39__track_automatic_mrp_routing.sql`. Full lab labels add
`common/V1.0.40__widen_lab_labels.sql`. The Rich Text Letter signature-stamp inputs reach
upgraded installs through `common/V1.0.41__rtl_provider_stamp_fields.sql`. Tickler and
consultation/eForm attachment sources add `common/V1.0.42` and `common/V1.0.43`. The
Consultations list filter indexes (#3976) add `common/V1.0.45`, and the field-note report privilege
adds `common/V1.0.46`. `common/V1.0.47` aligns the `measurementsDeleted` columns with
`measurements`. Provider signature identity is enforced by
`common/V1.0.52__enforce_provider_signature_identity.sql`. Rourke 2020 page III/IV
immunization notes (#4602) add `common/V1.0.57__preserve_rourke2020_immunization_notes.sql`.
On-behalf lab filing comments keep their full text through
`common/V1.0.58__preserve_on_behalf_lab_filing_comments.sql`. The security archive keeps each
record's MFA on/off setting (#5120, not the MFA secret) through
`common/V1.0.59__archive_security_mfa_setting.sql`; rows archived before it read NULL, meaning
"not recorded". The Patient Encounter Worksheet's Forms-menu registration is removed by
`common/V1.0.59.2__remove_patient_encounter_worksheet.sql` (#5089). The BC WCB form's reference lists
(body parts, natures of injury and sides, #5062) are restored by `bc/V1.0.59.3__restore_wcb_reference_codes.sql`,
which adds only missing rows, and new BC installs offer BC-AR 2020 instead of BC-AR and BC-AR 2007 in Add Form
(#5051) through `bc/V1.0.59.4__offer_current_bc_antenatal_record.sql`, which changes nothing once a clinic has
changed any BC antenatal row in Select Forms. Full linked-patient appointment names (#5067) add
`common/V1.0.59.5__preserve_full_appointment_names.sql`; it was renumbered from unreleased `V1.0.58`,
`V1.0.59`, `V1.0.59.1` and `V1.0.59.3` as release migrations merged first. A point version keeps it below
the `V1.0.60` floor. The collation and index corrections follow at `V1.0.59.6` and `V1.0.59.7`, and the
widening of `messagetbl.pdfattachment` to `MEDIUMBLOB` (#5444) at `V1.0.59.8`.
The CDS import migrations follow at `V1.0.59.8.1` and `V1.0.59.9`–`V1.0.59.26`.
Apply and merge these forward migrations in version order. If their merge
order changes after a release, renumber the still-unreleased migration before
shipping it. The coordination table contains no clinical data and does not
rewrite legacy memberships. All application instances must run the serialized
membership writer before relying on cross-instance duplicate prevention.

Published beta7 owns common `V1.0.59.33`. Main's unpublished signature-ownership migrations own common
`V1.0.59.34` and `V1.0.59.35`. The release line independently allocated those two numbers before main was
merged back, so its unpublished migrations were renumbered behind them: the BC history amount migration is
`bc/V1.0.59.36`, and RX groups, durable receipts and original versions follow at common
`V1.0.59.37`–`V1.0.59.39`. A database migrated by an unpublished release-branch build that recorded the old
numbers (`bc/V1.0.59.34`, common `V1.0.59.35`–`V1.0.59.37`) fails Flyway validation against this set and
must be rebuilt; no published package ever carried them.

The coordinated CDS transfer follows at common `V1.0.59.40`–`V1.0.59.49`: nullable native-field
witnesses (`59.40`), the export ledger (`59.41`), artifact attempts (`59.42`), the independent admin
import grant (`59.43`), the indexed HRM patient key (`59.44`), the held-patient record (`59.45`),
`measurementsDeleted` indexes by patient and by original measurement id (`59.46`, #6200), the
`cds_laboratory_result` index by local report (`59.47`), which the export's laboratory ownership
check needs for imported charts, the `cds_import_unit` index that orders one imported chart's
units by id (`59.48`), which the export's capture pages through, and the pointer to a stopped
export attempt's sealed finished-chart checkpoint (`59.49`), which a resumed attempt adopts from.
The first seven were numbered `59.38`–`59.44` until main's signature migrations moved the release
line; a development or test database built with those unpublished numbers fails Flyway validation
and must be rebuilt. No existing permission decision or clinical row is overwritten.
