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
           V1.0.59.50__cds_preparation_payload_capacity.sql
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
           V1.0.59.85__mobile_authorizations.sql
           V1.0.59.92__widen_patient_alert.sql
           V1.0.59.93__performance_indexes_round3.sql
           V1.0.59.100__native_form_ledger.sql
           V1.0.59.102__preserve_optional_invoice_history.sql
           V1.0.59.104__native_form_store.sql
           V1.0.59.105__index_patients_of_form_history.sql
           V1.0.59.106__index_releases_of_form_ledger.sql
           V1.0.59.107__index_patients_of_rehabilitation_study.sql
           V1.0.59.108__widen_person_numbers_of_forms.sql
           V1.0.59.110__widen_chart_copies_of_laboratory_requisitions.sql
           V1.0.59.111__widen_chart_copies_of_forms.sql
           V1.0.59.112__widen_form_texts_to_oscar_19_lengths.sql
           V1.0.59.114__smart_fhir_common_foundation.sql
           V1.0.59.118__separate_independent_hrm_reports.sql
           V1.0.59.120__date_cdl_reports_from_their_message.sql
           V1.0.59.122__mark_automatic_eform_follow_ups.sql
           V1.0.59.123__widen_eform_value_names.sql
           V1.0.59.125__use_numeric_rules_for_gad7_and_crl.sql
           V1.0.59.130__index_demographic_statuses.sql
           V1.0.59.133__record_verified_eform_stamp_signer.sql
           V1.0.59.134__native_form_binding.sql
           V1.0.59.135__align_hrm_fax_ids_and_index_lookups.sql
           V1.0.59.137__widen_hsfo_visit_a1c.sql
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
           V1.0.59.86__oneid_identity_and_gateway_foundation.sql
           V1.0.59.87__cms_and_dhdr_pcoi_foundation.sql
           V1.0.59.88__hrm_sftp_transport_and_audit.sql
           V1.0.59.89__olis_integration_and_audit.sql
           V1.0.59.90__smart_ereferral_econsult_foundation.sql
           V1.0.59.91__track2_hrm_olis_smart_ereferral_hardening.sql
           V1.0.59.94__on_performance_indexes_round2.sql
           V1.0.59.101__preserve_labreq07_order_fields.sql
           V1.0.59.103__preserve_antenatal_2020_history.sql
           V1.0.59.115__keep_ereferral_corrections_and_message_identity.sql
           V1.0.59.116__store_ereferral_appointments.sql
           V1.0.59.117__recognise_replaced_hrm_files.sql
           V1.0.59.119__record_when_ereferral_content_was_applied.sql
           V1.0.59.121__track_late_ereferral_answers.sql
           V1.0.59.127__index_oneid_token_cleanup_by_login.sql
           V1.0.59.128__raise_olis_answer_limit.sql
           V1.0.59.129__record_for_whom_olis_was_asked.sql
           V1.0.59.131__track_lines_deleted_with_bill.sql
           V1.0.59.132__disable_pho_serology_on_lab_requisitions.sql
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
           V1.0.59.95__bc_performance_indexes_round2.sql
           V1.0.59.109__widen_birth_types_of_antenatal_2003.sql
           V1.0.59.113__preserve_bc_rourke_2009_history.sql
           V1.0.59.124__preserve_bc_history_payment_amount.sql
           V1.0.59.126__grant_system_provider_ticklers.sql
           V1.0.59.136__normalize_legacy_bc_engines.sql
```

The **genesis baseline** is `V1` + the province `V1.0.1`/`V1.0.2` files (frozen). Everything from
`V1.0.3` onward is a forward delta. The highest migration in this branch is `common/V1.0.59.137`.
Allocate new migration versions in merge order. PR #6291 (MCEDT credentials) must renumber any
unpublished versions below the release tip before merging.
Flyway applies pending migrations in version order. With outOfOrder disabled, a lower version merged after an applied higher version is skipped. `develop` already uses
`V1.0.60` and above, so this release line stays below its floor (`scripts/flyway-released-migrations.txt`):
`common/V1.0.59.2` is #5089's, the two BC migrations of #5062 and #5051 are `V1.0.59.3` and `V1.0.59.4`,
#5067's appointment-name migration follows them at `common/V1.0.59.5`,
and the collation/index corrections occupy `common/V1.0.59.6` and `common/V1.0.59.7`.
The Messenger's PDF attachment column widening (#5444) is `common/V1.0.59.8`.
The CDS import migrations occupy `V1.0.59.8.1` and `V1.0.59.9`–`V1.0.59.26`.
OSCAR 19 text capacities are preserved by common `V1.0.59.27`, Ontario `V1.0.59.28`, and BC `V1.0.59.29` plus `V1.0.59.31` for the BCAR 2007 urine-culture field; common `V1.0.59.30` enforces the audited Consent history rule, and common `V1.0.59.32` keeps native archive text capacities and update timestamps aligned with the live fields (issue #5503).
The CDS export migrations occupy `common/V1.0.59.40`–`V1.0.59.50`.
Historical roster queries use the provider and roster-date index in `common/V1.0.59.50.1` (#5877), which `common/V1.0.59.50.2` makes sure serves the lookup; Ontario `V1.0.59.50.3` indexes the OHIP billing file owners.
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
`common/V1.0.59.81` and in `wcb` at `bc/V1.0.59.84`. Both shipped in 2026.08.0-beta11, so neither may be
renumbered or edited, comments included. Account-level MFA attempt tracking uses `common/V1.0.59.82`.
`common/V1.0.59.83` creates the provider booking configuration table on fresh installs and preserves
existing `AppointmentSearch` configurations. The patient alert (`demographiccust.cust3` and its
archive copy) becomes TEXT in `common/V1.0.59.92` (#6264, earlier numbered `V1.0.59.54`,
`V1.0.59.81` and `V1.0.59.84`; never published under those numbers). Its isolated-database regression is
`python3 scripts/test-patient-alert-migration.py`, run like the provider signature regression below.
`common/V1.0.59.85` adds the opt-in mobile registration, authorization, replay and revocation tables
(renumbered from unpublished `V1.0.59.84` after #6264; #7219 shares this migration).
Ontario Track 2 integrations occupy `on/V1.0.59.86` (ONE ID), `on/V1.0.59.87` (CMS/DHDR),
`on/V1.0.59.88` (HRM), `on/V1.0.59.89` (OLIS), `on/V1.0.59.90` (SMART/eReferral), and
`on/V1.0.59.91` (Track 2 hardening). Performance index round 3 (common) and round 2 (ON/BC) occupy
`common/V1.0.59.93`, `on/V1.0.59.94`, and `bc/V1.0.59.95`.

For these provider ID conversions, review any values longer than six characters before upgrading.
The migration stops and reports an example if a value will not fit. It restores leading zeros
only for a unique, nonzero numeric match. Review zero and ambiguous references manually.
For example, MariaDB stores both `4E2` and `00400` as the integer `400`. If both providers
exist, the migration leaves the reference as `400` for manual reconciliation.

The fourteen native form migrations run from `V1.0.59.100` to `V1.0.59.113`.
Versions 101 and 103 apply only to Ontario, and 109 and 113 only to BC. Discard and rebuild
disposable trial databases that used an earlier draft numbering, and those that ran `V1.0.59.100`
before `common/V1.0.59.81` and `bc/V1.0.59.84` arrived from the release line. Never repair a live
migration history to accept a different script at an existing version.

`common/V1.0.59.100` adds the native form ledger and supplemental note tables. Run
`sudo carlos-ctl db-migrate` before enabling the new routes. The migration performs
no data copy. Keep these tables with the chart during backup, restore and rollback.

`on/V1.0.59.101` adds ten nullable columns to `formLabReq07` for the clinician copy,
PSA selections and coverage, and fecal occult blood tests. Run `sudo carlos-ctl db-migrate`
before returning Ontario requisitions to service. Earlier rows retain their original data.
Missing answers remain unknown. An older installation that discarded answers cannot recover
them from the requisition row. British Columbia has no 2007 requisition table. A database
that ran OSCAR's `update-2009-01-26.sql` already has the name and address of the clinician
as short `VARCHAR` columns. They become `MEDIUMTEXT` in `utf8mb4` with their text unchanged;
a `LONGTEXT` stays one.

`common/V1.0.59.102` creates the missing Personal Invoice history table in both
provinces. `on/V1.0.59.103` supplies the three BC-AR 2020 history tables in
Ontario. Both migrations leave existing tables and rows intact and make
no menu or billing changes. Verify any pre-existing definition against
the province contract before import. A view, an ambiguous case-sensitive
table name or a populated partial BC-AR family stops the corresponding
migration before any new clinical table can mask the original records.
Verify and restore the complete family from backup before retrying.
A partial creation containing only empty tables can safely resume.
See [OSCAR history and recovery](../../../docs/native-forms/import-validation.md).
Run the isolated regression with
`python3 scripts/test-native-form-history-migrations.py` on a disposable local server.

`common/V1.0.59.104` adds the seven tables of the generic native form engine. It
registers each relation of `encounterForm` that has an identifier and a patient
column in `native_form_source`, as history only. The reception assessment, counsellor
assessment and discharge summary, which CARLOS removed from its lists, are registered as
`suppressed`; an inventory of the site can list them again. It reads no form row and changes no
existing table. A table or view of the same name that is not from this migration
stops it before anything is created. Back up and restore these tables together with
`native_form_ledger`, `demographic` and the original form tables.

Where an import from OSCAR has registered the reception or counsellor assessment before this
migration runs, the log shows up to two warnings `1062` (duplicate entry) for
`native_form_source`. The entry that was there first is kept, and nothing is lost.

`common/V1.0.59.105` adds the index `idx_native_form_patient` on the patient column of each
original form table that has no index starting with it, because the history of a chart
asks all of them. It names no table: it reads `native_form_source` and the form tables of
the database. It changes no row and can be repeated. A table that has reached an index
limit of the server is left without one, and the warning of the migration names it. A form
table that an import adds later gets no index from here. `native_form_answer` and
`native_form_note` get the same index, because an export asks them for each patient.

`common/V1.0.59.106` adds the index `idx_native_form_release` to `native_form_ledger`. Before an
original page saves, CARLOS asks through it whether the engine has already written into the
same table. It changes no row and can be repeated.

`common/V1.0.59.107` gives `rehabStudy2004` the index `idx_native_form_patient` too. Its name
does not begin with `form`, and a new installation registers it after migration 105. It changes
no row and can be repeated.

`common/V1.0.59.108` widens the columns of `formLabReq`, `formLabReq07`, `formLabReq10`,
`formConsult` and `formCounseling` that hold a health, practitioner, chart or telephone number
and are shorter than the number in the chart. It keeps every other property of these columns,
never makes one shorter, changes no value and can be repeated. A number that was cut before
stays cut. The table `wcb` keeps its widths, because Teleplan claims are built from it.
`formInvoice.c_phn` keeps its 20 characters, because the released carlos-ctl copies that table
only between columns of the same type. Raise it together with the next carlos-ctl release.

`bc/V1.0.59.109` widens `pg1_deliType1` to `pg1_deliType5` of `formBCAR` from 15 to 30
characters, as in `formBCAR2007` and `formBCAR2012`, because the longest choice of the form's own
list has 27. It keeps every other property of these columns, never makes one shorter, changes no
value and can be repeated. A choice that was cut before stays cut.

`common/V1.0.59.110` widens the columns of `formLabReq`, `formLabReq07` and `formLabReq10` that
hold a copy of a name, an address or a postal code and are shorter than the longest text that the
form composes from the chart (`demographic`, `provider`, `clinic`, `program`; corrections COR-195
and COR-197). It keeps every other property of these columns, never makes one shorter, changes no
value and can be repeated. A text that was cut before stays cut.

`common/V1.0.59.111` does the same for 54 columns of 19 other original forms (COR-198); the 10 chart-copy
columns of `formBCNewBorn`, `formBCNewBorn2008` and `formBCClientChartChecklist` are widened directly to
`MEDIUMTEXT` in `V1.0.59.112` so those wide tables are rebuilt only once. They hold copies of the name,
address, city or postal code of the patient, or of the names of the clinic and of clinicians (for a
specialist also the address). Each column gets the length of the longest text that the form writes; the
header of the file explains the lengths. These columns stay shorter:

- `formInvoice.patientName`, `c_address2` and `c_phn`, and `formRourke2017.c_pName`: the import of
  OSCAR 19 data copies these two tables only between columns of the same type.
- the columns of `wcb`: they have the width of the claim.
- `formWCB`, `formBCClientChartChecklist.patientName`, and `t_name` and `t_address1` of
  `formCounseling`: no program fills them.

`common/V1.0.59.112` gives 557 text columns of five original forms at least the length that they have in a
new database of OSCAR 19 for British Columbia (build 5040), where they are `TINYTEXT` and `TEXT`. CARLOS
had 1 to 255 characters there, so a longer text could not be saved, and one such text stopped the import.

- `formBCNewBorn` (152 columns), `formBCNewBorn2008` (172) and `formBCClientChartChecklist` (219) get
  `MEDIUMTEXT`. That many `VARCHAR(255)` do not fit into a row of 65,535 bytes, and `TINYTEXT` holds fewer
  characters than before when they need three or four bytes. When any of these InnoDB tables still uses the
  legacy `COMPACT` or `REDUNDANT` row format, the same `ALTER TABLE` upgrades it to `ROW_FORMAT=DYNAMIC` so
  off-page `MEDIUMTEXT` storage never hits InnoDB `ERROR 1118` on wide simultaneous writes.
- `formIntakeInfo` (10) and `formInternetAccess` (4) get `VARCHAR(255)`, and `MEDIUMTEXT` for
  `ethnoCulturalGr`, `anyHealthPb` and `internetOtherTx`, which are `TEXT` in OSCAR 19. Ontario has these
  two tables as well and gets the same columns.

It keeps every other property of these columns, never makes one shorter, changes no value and can be repeated.

An index that a clinic made itself can stop `common/V1.0.59.112`. This happens when the index covers one of the new
`MEDIUMTEXT` columns together with another column (error 1071, `Specified key was too long`), or when it covers any
column that this migration widens and the table has the row format `COMPACT` or `REDUNDANT` (error 1709,
`Index column size too large`). The migration then fails and changes no value. Keep the service stopped and look at `SHOW CREATE TABLE`
for the five tables: CARLOS and OSCAR 19 index only `ID` and `demographic_no` there. Note the definition of any other
index and remove it with `ALTER TABLE <table> DROP INDEX <name>`. Check that only `1.0.59.112` is recorded as failed, then
run `sudo carlos-ctl db-repair`, `sudo carlos-ctl db-migrate` and `sudo carlos-ctl db-validate`. A clinic that needs the
index can make it again afterwards with a length for each text column, such as `c_surname(50)`. An index on one text
column alone, in the default row format, does not stop the migration: MariaDB keeps it and limits it to the first 768
characters.

A server with `innodb_strict_mode` refuses to rebuild some of the tables of 108 to 112, because a row with
every column full would not fit into a page. These migrations switch it off (and raise `group_concat_max_len`)
while they run, execute each `ALTER TABLE` under `STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO,ALLOW_INVALID_DATES`,
and restore the session's previous values even when they fail. `common/V1.0.59.107` likewise runs under
`ALLOW_INVALID_DATES,NO_AUTO_VALUE_ON_ZERO`, and `on/V1.0.59.101` restores `sql_mode` inside an exit handler.
The rows that are stored fit as before.

`bc/V1.0.59.113` preserves all 288 additional flags of the BC edition of `formRourke2009`
on the standard 1,227-column table. Added columns are nullable so missing answers stay distinct
from explicit zeros. Review other table layouts before importing.

The common SMART foundation follows BC's Rourke history migration at `V1.0.59.113`.
Use `common/V1.0.59.114` and follow the [SMART upgrade preflight](../../../docs/plans/smart-fhir-7484.md#ontario-upgrade-preflight).
Rebuild disposable databases that applied the unpublished `V1.0.59.96` draft.

`on/V1.0.59.115` keeps a partner's correction beside the referral until a clinician decides on it,
records which sender a message ID belongs to, and compares partner-chosen IDs exactly.
`on/V1.0.59.116` stores the appointments a partner reports for an eReferral.
`on/V1.0.59.117` records the size and time of HRM files to detect a replaced file.
`common/V1.0.59.118` marks an HRM report that shares its number with a different report of the
patient, in an invisible column for the same reason as `V1.0.59.74`.
`on/V1.0.59.119` records when an eReferral's current content was applied, so that a clinician
can tell when a pending correction is older than that content.
`common/V1.0.59.120` gives undated CDL reports the date in their stored message so corrected
versions are linked.
`on/V1.0.59.121` keeps a late request to see a patient visible without changing the order of
the specialist's answers.
`common/V1.0.59.122` marks automatic eForm follow-up attachments so a manual tickler cannot
suppress a reminder.

`common/V1.0.59.123` widens the field name of a stored eForm answer (`eform_values.var_name`)
from 30 to 255 characters (#6913). Names truncated before the upgrade cannot be recovered.
`bc/V1.0.59.124` widens the payment column of the BC billing history to ten characters so
a debit or refund keeps its cents beside the minus sign.
`common/V1.0.59.125` gives the measurement types GAD7 and CRL the numeric rules their
seeded rule IDs never named. Run `python3 scripts/test-measurement-validation-migration.py`
like the regressions below to check both provinces' seed rows.
`bc/V1.0.59.126` grants the system provider `-1` the tickler right its chronic-disease reminders need.
`on/V1.0.59.127` indexes the ONE ID token clean-up queue by login so a password change does
not wait for another user's token.
`on/V1.0.59.128` raises the OLIS answer limit from 4 to 10 MiB, including for clinics that
still have the former default, and clears page pointers that polling no longer uses between runs.
`on/V1.0.59.129` records in the OLIS transaction log which practitioner requested the query.
`common/V1.0.59.130` indexes `demographic.roster_status` and `demographic.patient_status`
so the master record and add-patient menus can skip repeated values (#7689).
`on/V1.0.59.131` records the prior status of service lines deleted with a bill. Older deleted lines remain unmarked.
`on/V1.0.59.132` disables superseded Public Health Ontario lab presets.
`common/V1.0.59.133` records the verified strict signature stamp provider separately from editable eForm fields.
`common/V1.0.59.134` records one site writer decision per installed form. A rerun preserves matching tables and refuses conflicting definitions without changing historical rows.

`V1.0.59.96` through `V1.0.59.99` remain unused because the native form migrations merged first.
Rebuild disposable databases that ran the draft migrations from PR #7555 before their renumbering.
Rebuild disposable databases that applied the draft eForm migration numbered `V1.0.59.132` in PR #7913.
Rebuild disposable databases that ran the draft `V1.0.59.134` before the retry check in PR #7933.

`common/V1.0.59.137` widens the stock `form_hsfo2_visit.A1C` column for historical imports.
A value already clipped to 0.999 cannot be inferred. Check the original records before correcting it.

The next available version is `V1.0.59.138`.

Verify a backup before upgrading. Keep the service stopped if the conversion fails.
Check `sudo carlos-ctl db-info`, fix the cause and confirm that only the failed
`1.0.59.72` needs repair. Then run `sudo carlos-ctl db-repair`, `sudo carlos-ctl db-migrate`
and `sudo carlos-ctl db-validate` before starting the service. Never use repair to
accept a changed checksum. A later data restore can put legacy values back after
Flyway has recorded success. Use `sudo carlos-ctl phone-convert --dry-run` to review
counts, then `sudo carlos-ctl phone-convert` with the service stopped.

Rebuild disposable databases that applied the unpublished ChartSpace migration at
`1.0.59.71` before testing this release. That version now belongs to the phone migration.

Schedule a maintenance window and stop the application nodes before applying
[`V1.0.59.57`](common/V1.0.59.57__widen_bpmh_medication_history.sql). This migration rebuilds the `formBPMH` table.

`V1.0.59.1` is an intentional gap: #5067's migration was renumbered as release migrations merged first.
PR #3996's unpublished attachment migrations were renumbered from V1.0.37/V1.0.38 to
V1.0.42/V1.0.43 so databases already running release migrations through V1.0.41 apply them.
The V1.0.31/V1.0.35/V1.0.37/V1.0.38 gaps are intentional. Apply the present migrations in version order;
do not enable `outOfOrder` to fill gaps. The version line is global:
the shared `common/` line is in EVERY database's path, and on an **already-migrated database**
Flyway (no `outOfOrder`) never applies a new migration numbered below the highest it has already
run — including `common/V1.0.52` on either province after this change. A hypothetical new `bc/V1.0.11` would
apply fine on a fresh install (version order places it before `common/V1.0.52`) but would silently
never run on existing BC databases and would fail `flyway validate` there — so never number a new
migration at or below the global high-water mark, even if that number was only ever used under the
other province. Check every active branch inventory (release and develop) before allocating a
version, never renumber a published migration, and do not silently enable out-of-order migration
during promotion. See [the release process](../../../docs/release-process.md) for branch promotion
rules.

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
