# Normalize contact phone and fax numbers and preserve originals through upgrades

Addresses #7148 as part of #7173. The owner approved this feature on `release/2026.08` as an exception, following #5442 and #5444. The forward merge and migration numbering for `develop` belong to #7153. Click-to-dial links (#852) and search performance (#3153) remain separate.

## What changes for a clinic

Entering `(604) 555-0123 x22` gives `604-555-0123 ext. 22` on screen and `+16045550123;ext=22` in storage. One number object supplies the stored, readable and provider-specific forms. International numbers display with the country code. Canadian 310 service numbers keep their seven-digit display. Previously issued letters, clinical forms, billing snapshots and queued fax jobs keep their own values.

- **Editing.** Common punctuation and a domestic leading 1 are accepted. A supported typo correction is shown for review. Empty labels and placeholders such as an untouched area-code prefill can leave a number empty. A separate Ext box takes the inline extension if empty or equal. Conflicts, annotations and incomplete numbers require correction. Server validation also applies without the browser helper. Unrelated edits preserve untouched legacy text and omitted disabled fields. Machine inputs can retain unconvertible text in notes or the protected archive.
- **Preference.** A star at either end of a patient number selects Preferred for home, work or cell. The preference is saved separately. A unique legacy star can supply it when there is no preference record. Clearing a preference suppresses that fallback. The `preferredPhone` eForm field now honours work and falls back through home, cell and work. The REST contact path retains its own fallback order.
- **Finding and printing.** Searches recognize the usual spellings across home, work and cell, including formatted legacy values. A search with no digits cannot match every contact. Exact phone lookups compare the base and, when supplied, the extension including leading zeroes. Results still follow the applicable patient status and access filters. Lists, labels, dashboards, forms and bundled reports can show readable numbers. Sorting and direct SQL, including Query by Example and Report by Template, see stored values. Check custom filters, eForms and extracts before use.
- **Sending.** Equivalent letterhead and account numbers can preselect the sender. Providers with usable fax numbers can appear in the recipient directory. Cleared, conflicting or unusable destinations can disappear. Confirm both parties. A pharmacy whose fax was emptied needs a usable fax on its next edit. Typed destinations need a complete number. An extension can appear on the immediate cover and is excluded from dialling, including copies and resends. The queue retains the destination alone. For a new full domestic number, middleware uses ten digits and SRFax uses eleven including the leading 1. Unchanged middleware retries retain the queued leading 1, including on Canadian 310 numbers. SRFax adds the international access prefix once. Configured sender lines require a domestic number without an extension.
- **Exchanges.** REST and SOAP send readable values and separate preferences. Keep each endpoint's existing omission and clear semantics in mind. Conversion alone does not advance SOAP patient update timestamps. Patient and staff HL7 input recognizes structured XTN components. An empty supplied field can clear a number. Prescription HL7 uses readable text. CDS splits extensions from base numbers and reconciles retained source data. Legacy CDS 4 can emit ten domestic digits where the original included a leading 1.

### Two choices for exchange formats

The owner settled these on 2026-12-10. **Neither was checked against the receivers' implementation guides.**

1. FHIR uses readable E.123 national or international notation. An extension stays in the value. Only an emitted preferred phone gets `ContactPoint.rank` 1. A star never travels in the value.
2. WCB and Teleplan use a three-digit area code and seven subscriber digits. Extensions are excluded. Both fields are empty for numbers outside North America because the fields cannot represent them. Existing fallback handling for incomplete legacy billing values is covered separately.

### Preset fax destinations needing attention

The B0/B16 handoff records 923 direct occurrences in the external `eformbox` collection, covering 264 distinct values. Two malformed presets occur twice each including their `National_Forms/` copies. Correct these with the template owners before use.

| Template | Preset | Problem |
| --- | --- | --- |
| `EDITHexpecteddeathinhome.html`, line 105 | `705-` | Area code alone |
| Ruxience Pfizerflex PSP 2021 | `833-9588-3539` | Extra digit, no reliable correction |

Five empty presets account for ten more occurrences. A required send refuses all 14 incomplete or empty occurrences. The handoff comparison reports matching SRFax digits for the 909 complete occurrences. Middleware dropped an optional leading 1 in 418. Including indirect presets and programmatically inserted options, the recorded comparison covered 1,465 occurrences with 1,451 complete numbers and 922 such middleware differences. These are historical payload comparisons. They establish neither live delivery nor current external template contents.

### Dialling decision for the release owner

The BC replay found identical SRFax payload digits on 16,132 ordinary directory values. For new middleware submissions, 236 of those values lost an optional domestic 1. Confirm that deployed middleware accepts ten-digit domestic dialling before rollout. Exact reproduction on new submissions would require preserving the original dialling preference. Tests used local payload capture. No fax was transmitted.

## Upgrade and recovery

**Verify a restorable full backup and stop writers before conversion.** There is no automatic undo. Review the dry-run counts with the clinic. Supply `--local-area-code` only when the clinic confirms a single area code for eligible seven-digit phones. The converter never infers it from clinic settings or completes a local fax this way.

The common migrations V1.0.59.71 and V1.0.59.71.1 widen storage and establish the transactional originals archive, including adopted schemas. `db.migration.common.V1_0_59_72__Convert_phone_numbers` is the sole new class outside the CARLOS namespace so Flyway can discover the Java migration. Use the matching package and `carlos-ctl` 1.5.0 or later. Run conversion after the final copy or seed on OSCAR 19 imports, development and demo installations. A clean repeat records a run and changes zero contact values. Startup enables automatic display mapping after a recorded run and a clean storage check.

Review emptied numbers, moved notes, corrections, preferences and custom queries under **Administration → Phone numbers to review** before clinical use. Patient details require chart access. Marking a list seen preserves the physical originals in `phone_number_original`. See the [phone guide](../../../phone-numbers.md), [OSCAR 19 import guide](../../../o19-import-deb.md) and [release notes](../../../release-notes-2026.08.md).

## Evidence and remaining release checks

The [integration record](integration-review.md) separates the reruns from historical handoff results. The following timings use one disposable MariaDB application database with 3,000 developer charts and 7,000 added synthetic charts. Timings reflect this shared runner.

| Measurement on 10,000 synthetic patients | Result |
| --- | --- |
| Conversion | 36.164 seconds for 28,707 physical changes |
| Administration menu click to review page loaded | 1.293 seconds with 14 lists, then 495 ms and 348 ms on repeat loads |
| Startup storage check | 231 ms |
| Standalone check after the browser workflow | 1.335 seconds with zero residual values and zero skipped fields |

Before merge, review the middleware decision, confirm the companion release and installed package lifecycle, run the full release and signed-in browser suites and validate the actual Podman image. The release-wide test ownership and historical sign-offs require separate attention. Keep clinical cutover on hold until these checks are complete.

## Defects addressed in these paths

- Correct the work-preference lookup, ten-character search-result grouping, dropped preference star and cases where the old formatter mistook a local number plus extension for a domestic line.
- Replace inconsistent send-time and pharmacy checks, prevent extension digits entering a fax, match specialist fax history with or without a leading 1 and encode cover-page copy recipients through the shared representation.
- Align provider add/edit input limits, show a field-level provider validation error (#7148) and allow clearing provider and prescription contact preferences. Preserve specialist private and cell numbers, disabled contacts and appointment-card key precedence.
- Remove the accidental add-patient area-code save and repeated empty Master Record extra rows. Preserve complete contact display, handle a missing appointment-mail phone and join eForm site numbers without deleting extension separators.
- Read structured HL7 patient and staff numbers, widen narrow history and form columns, remove the old 20-character CDS storage obstacle and separate inline CDS extensions on export.

## Separate follow-ups from the design review

These are triage items. Confirm the remaining scope before filing, as some paths changed during implementation.

- Check residual cover-page recipient serialization and legacy CDS 4 five-character extension clipping, particularly paths without a visible warning. Both SOAP transfer classes still assign filtered `phone2` to `phone`. Review FHIR telecom selection by use and rank, the ten legacy lab display handlers and whether `HL7CreateFile` and the BIS well-baby builder have callers.
- Reconcile WCB correction's work phone with the view's home phone. Check patient-add transaction boundaries and raw history inputs, repeated escaping of provider comments, length limits on HL7 patient updates and REST pharmacy writes, stale specialist-add submissions and the unpopulated `ProgramTo1` phone and fax fields.
- Verify the BC catalogue migration and Hibernate version references in `CLAUDE.md`, package migration guidance in `docs/database-schema-management.md` and ordering for #6291's reserved `V1.0.59.68` on databases already past it. The last two were reported for follow-up in the specification.

<details>
<summary>Why existing tests changed</summary>

Compared with df75724 through c10f9d048. Names omit the file extension and Playwright checks suffix. Rows include related fixture and setup changes. Additional regression cases that only add assertions do not replace existing expectations.

### Migration, packaging and release tooling

| Existing tests | Reason for the change |
| --- | --- |
| `FlywayRunnerNotesTest` | Nine temporary procedures can now be absent before creation, up from eight with the additional schema setup. |
| `test_ci_browser_fixtures` | The selected browser fixture count rises from 21 to 22 with the phone input browser check. |
| `test_lifecycle_baselines`, `test_package_lifecycle`, `deb-upgrade-snapshot.test`, `flyway-migration-versions.test` | The CLI dependency floor moves from 1.3.9 to 1.5.0. Include the Java conversion as migration 1.0.59.72 in both provinces, upgrade snapshots and duplicate-version checks. |
| `test_rehab_study_entity_generator`, `RehabStudyEntitySchemaContractUnitTest`, `test_generator` | Allow the specific later widening of formIntakeInfo.phone, continue detecting unrelated DDL and check migration inputs against the compiled field list. |
| `CdsExportSourceCatalogueUnitTest` | An additional schema table raises the catalogue count from 513 to 514 and shifts the two checked positions from 460/493 to 461/494. |

### Browser flows and JavaScript

| Existing tests | Reason for the change |
| --- | --- |
| `admin-manage-sites`, `audit-log-demographic-edit`, `billing-bc-referral-doctors`, `clinic-address-admin`, `concurrency-demographic-edit`, `consultation-health-care-team`, `demographic-edit-update`, `demographic-edit-update.test`, `demographic-stale-edit-recovery`, `provider-record-admin` | Seven-digit fixtures require an area code on edit. Use full numbers, assert the international storage spelling in SQL and the readable spelling after reload or stale-form recovery. Clinic delimiters and other fields retain their original punctuation. |
| `consultation-appointment-clear-will-book`, `consultation-appointment-time`, `consultation-followup-actions`, `consultation-labs-not-included`, `consultation-letterhead-title`, `consultation-multisite-site`, `consultation-overdue-tickler`, `consultation-pdf-cjk`, `eform-template-consult`, `get-reject-consult-config`, `multisite-schedule-visibility`, `rx-preview-visit-site-isolation` | Seed canonical phone and fax columns directly so unrelated scheduling, consultation, site, eForm and prescription scenarios start on a clean converted database. |
| `consultation-correctness`, `consultation-directory-crud`, `consultation-edit-status`, `consultation-services-admin`, `contact-external-professional` | Use complete directory entries. Verify formatted phone and fax text survives copying, editing, conflict redisplay and reopening. |
| `consultation-letterhead` | Seed stored account and letterhead values and expect readable clinic, provider and posted letterhead text. |
| `consultation-health-care-team.test`, `consultation-referral-controls.test` | The output-encoding check accepts a nested accessor inside the encoder. Sender precedence now passes through the shared cover sender selector. |
| `consultation-submit-and-fax`, `eform-toolbar-fax-recipient` | Submit complete destinations. Exercise inline correction, quoted copy names, extension display and the selected eForm recipient without printing contact data in assertion messages. |
| `demographic-postal-validation.test`, `demographic-registration-dates.test` | Remove the retired formatPhoneNum stub and extraction boundary. Postal and registration date behavior is unchanged. |
| `dob-search-keyword.test`, `patient-search-modes`, `patient-search-modes.test`, `pharmacy-list-filters.test` | Check appointment classification with and without the helper. Normalize phone spelling and strip inline extensions for base searches. Compare against digit-based home, work and cell matching while preserving status filters and date/HIN routing. Check the optional domestic prefix in pharmacy filters. |
| `fax-resend.test`, `rx-write-failure-notification.test` | Resend validates and displays the readable replacement before submission. Refuse incomplete or malformed input and cover extension notices. Pharmacy add and edit now check errors before confirmation and retain typed values for retry. |

### Forms, persistence and reports

| Existing tests | Reason for the change |
| --- | --- |
| `MSPReconcileHistoryUnitTest`, `RejectionReportTemplateUnitTest` | The rejection history and CSV checks now start from stored phone columns and expect readable numbers with extensions. The template renderer is shared by both tests. |
| `AddReferralDoc2ActionUnitTest`, `SitesManage2ActionUnitTest`, `EctConConfigurationWrites2ActionUnitTest` | Submit the named request parameter as well as the bound field. A present full number is editable and an omitted field must survive. |
| `DemographicNullableFieldsFlushIntegrationTest` | Blank or null phone setter input produces an empty phone column. The other nullable-field expectations stay independent. |
| `AdminEntityBindingAndFacilityScopeUnitTest` | Require a stale clinic ID to leave the managed row unchanged and return 409. Continue to check that the matching ID accepts edits and deactivation. |
| `Contact2ActionUnitTest`, `DemographicExtService2ActionUnitTest`, `DemographicAddRecord2ActionSubmissionUnitTest` | Pass the request into contact persistence and exercise real extra keys and registration writes. Verify audit field names or generic registration messages without recording the submitted value or patient identifier. |
| `MasterRecordEditPageJspIntegrationTest`, `DemographicUpdate2ActionStaleFormUnitTest` | The selected line gains a Preferred label. Include preference conflicts and omitted legacy values in stale-form coverage, retaining the original city and home conflict checks. |
| `DemographicAdd2ActionTest`, `DemographicIdentifierPreservationMariaDbIntegrationTest`, `DemographicConvertedFieldLimitsUnitTest`, `DemographicIdentifierPreservationTransactionIntegrationTest`, `DemographicServiceUnitTest` | Update mock wiring for the action and extras service and provide login context to the write policy. The identifier preservation and field-limit assertions still apply. |
| `DemographicUpdateDaoTransactionIntegrationTest` | Use a full cell number so update, rollback and extra-row ownership tests exercise contact writes. Check readable results separately from physical values and original records. |
| `UserPreference2ActionPasswordPolicyUnitTest`, `ProEditFaxNum2ActionUnitTest`, `ProEditPhoneNum2ActionUnitTest` | Use the shared validation result and field errors. Invalid changes can read existing properties but must write nothing. Empty fax now clears it and a labelled extension is valid. Keep password policy checks independent. |

### CDS and clinical exchanges

| Existing tests | Reason for the change |
| --- | --- |
| `CdsExportConsultationLetterComposerUnitTest`, `CdsClinicalStorageMariaDbIntegrationTest`, `CdsDemographicCarrierRoundTripUnitTest` | Letters and restored entities expose readable numbers, including extension labels. Verify stored form separately instead of relying on incoming punctuation or repeated spaces. |
| `CdsExportContactFieldReconcilerUnitTest`, `CdsDemographicRelationsServiceUnitTest` | Compare imported contact and pharmacy values using their stored forms. Use a valid numeric extension when testing replacement and a value beyond the widened limit for overflow. |
| `CdsCareContactUnitTest`, `CdsCoreProjectionUnitTest` | Use an unmistakably short input for a refusal. Project usable numbers and extensions separately, retain unusable input in notes and test the native over-width guard directly. An explicit exchange plus a seven-digit local component is ambiguous and goes to the comment. |
| `PrescriptionQrCodeUIBeanUnitTest` | Pass the companion extension map to the prescription message builder so the QR path exercises the same patient telecom output. |

### Fax and prescribing

| Existing tests | Reason for the change |
| --- | --- |
| `EctConsultationFormFax2ActionUnitTest`, `Fax2ActionAuthorizationUnitTest`, `Fax2ActionDocumentClaimUnitTest`, `Fax2ActionQueueUnitTest` | Use valid complete primary numbers so authorization and document-claim tests reach their intended checks. Correctable recipient failures return to preview, preserving the claim and preventing a queue write. Inactive or missing senders still fail. Check the actual queued copy digits. |
| `EctConsultationFormRequest2ActionUnitTest`, `EctConsultationFormRequestUtilUnitTest` | Supply the manager to the extracted attachment helper. Check fax-history matching across domestic prefixes, international values and displayed extensions. |
| `FaxSenderTest`, `FaxProviderClientFactoryTest` | Update sender mocks and provider test doubles for the explicit destination number passed to the transport. |
| `FaxManagerImplUnitTest` | Check unchanged retries and typed replacements for domestic and 310 numbers. Test malformed replacement numbers separately from job-state refusals so the validation reason and unchanged original job can be checked. |
| `FrmCustomedPDFServletUnitTest`, `RxFaxPipelineRegressionUnitTest`, `RxPharmacyDataComposePhoneUnitTest`, `RxSatelliteClinicAddressUnitTest` | Use readable numbers in PDF text, layout, pharmacy and satellite address assertions. A line break leaves the legacy pharmacy text untouched and only the chart note collapses whitespace. Check the typed pharmacy destination and the notice that extensions are excluded from dialling. |
| `RxPharmacyDataUnitTest`, `RxManagePharmacy2ActionTest` | Accept valid ten-digit signed INT pharmacy IDs, refuse overflow and route add and edit through the shared save operation. |

</details>
