# EPSILON field and consumer contracts

The pilot covers `hl7TextMessage.type=EPSILON` routed as `HL7`. Legacy Epsilon and CML records remain separate. The table and column alone cannot identify an eligible result.

## Field roles in Ontario and British Columbia

[TemporalFields](../../../src/main/java/io/github/carlos_emr/carlos/temporal/TemporalFields.java) groups seven physical columns into five roles. [TemporalFieldsContractUnitTest](../../../src/test/java/io/github/carlos_emr/carlos/temporal/TemporalFieldsContractUnitTest.java) reconciles them with each provincial inventory and checks the pairings. Each table uses `id` as the primary key. Dates are nullable. Both CDS precision columns are required.

| Role | Reference for the pilot | Compatibility requirement |
| --- | --- | --- |
| Report sort key | `hl7TextInfo.obr_date` can represent first-order OBR-6 or message creation MSH-7. | Preserve the indexed string. Recover the selected role from the matching report version before deriving a new projection. |
| Observation | `measurements.dateObserved` is a legacy local clock. Check the original OBX-14 and its order, patient and repetition. | Retain the existing value. Filing time and a whole-second projection cannot establish missing source precision. |
| Archived observation | `measurementsDeleted.dateObserved` belongs to the deleted version. | Keep the archive ID, original ID and patient binding. Never borrow the current correction's timestamp. |
| CDS collection | `cds_laboratory_result.collectionDate` and `collectionPrecision` | Read the structured pair and enforce source restrictions. Do not infer from a generated HL7 copy. |
| CDS requisition | `cds_laboratory_result.requisitionDate` and `requisitionPrecision` | Preserve its own precision, source and restrictions even when both date values happen to agree. |

For native EPSILON events preserve the raw token, offset and supplied precision. Resolve a local clock only with a trusted sender zone and unambiguous rules. An unknown, partial, invalid or conflicting value remains distinguishable. Never use the JVM default, midnight or today to repair it. See the [approved plan](plan.md) for precedence and recovery.

## Implemented checks and remaining decisions

The [rehearsal adapters](rehearsal.md) require an explicitly selected disposable database. The ordinary filing and reader paths retain their previous defaults.

| Interface | Contract under test |
| --- | --- |
| `ClinicalDate` | Represent year, month or day. `possibleDays()` gives inclusive calendar bounds and `exactDate()` is empty for a partial. Calendar years 1 through 9999 remain usable independently of SQL capacity. |
| `EpsilonTimestampParser.parse` | Pass the original TS time component and an optional trusted sender zone. Absent, empty, explicit HL7 null and invalid are distinct. Only second or finer precision can resolve. The pilot accepts up to four fractional digits and uses the native CDS offset limit of ±14 hours. Test supplied offsets over the full interval represented by partial values. An impossible offset is a conflict. A possible offset never adds precision. Preserve the original separately. |
| `ClinicalMoment` | Read the source date, supplied offset and precision separately. Only a resolved observation supplies `resolvedInstant()`, `inZone(zone)` and `calendarDateIn(zone)`. Never use an empty view as permission to substitute another clock. |
| `ScheduledTime` and `FieldNoteDateRange` | Keep the booking local. A repeated clock needs a valid confirmed offset. Compute report midnights independently in the requested regional zone. The explicit overload rejects fixed-offset rules. The existing two-argument report method retains the server default. |
| `UtcDateTime` | Validate the final UTC value against DATETIME(6) capacity, years 1000 through 9999 and whole microseconds. The test converter binds a UTC LocalDateTime directly. Applying this new binding to a legacy TIMESTAMP would change its meaning. |
| `ClinicZone` and `TemporalSessionValidator` | Compare a supplied named clinic zone with explicit launcher, JVM and CDS settings. Check the actual session name and representative historical and future clocks on a borrowed connection. The UTC role requires an explicit +00:00. The verifier does not alter connection state. |

The two repository EPSILON fixtures have 108 empty OBX-14 fields across 12 orders. All 12 OBR-7 fields are empty and the OBR-14 receipt fields contain minute precision. The test checks them separately. Neither these samples nor the synthetic suite establish a policy for real clinic data.

A one-connection `OscarTrackingBasicDataSource` test deliberately returns the Toronto connection in UTC. It checks the physical connection ID on the next borrow and requires the verifier to reject clinical use without changing the clock. The test then explicitly sets Regina, Dawson Creek, Vancouver and Toronto in turn and checks their clocks against Java. A third borrow must still match Toronto. The release pool retained the UTC setting on both MariaDB 11.4.14 and 11.8.8 in this test. Checking only the connection creation settings would miss that change. The application enforces the check on each borrow when a rehearsal is configured.

Keep the independent CDS parser and its ruleset fingerprint unchanged until CDS actually uses the new classes. At that point include every new rules dependency and nested class in the fingerprint and confirm recovery of prepared imports. The rehearsal uses the persistent configuration, launcher, pool, reporting and CLI checks. Site approval and a restored-site exercise remain open. Existing clinical reader, permission and export evidence remains required.

### Independent checks for the isolated pilot

The session validator checks the four pilot regions only. It compares seven sample instants against literal offsets reviewed against IANA tzdb 2026f before comparing the session clocks. Vancouver in January 2030 is UTC−07. Older rules such as 2026a return UTC−08. An unreviewed region, a wrong session name, a missing clock or a JDBC warning stops the check. The samples do not certify every transition or replace site approval.

Call `TemporalSessionValidator.verifySite` only on a restricted pilot connection. The caller supplies the independently approved zone, revision, original launcher setting and CDS properties. The check compares the effective JVM zone, both CDS settings, the borrowed session and exactly one row in `temporal_configuration`. A missing table or row, a second row, a mismatched revision or a changed Java rules version blocks the check. Recheck after every borrow. Close the lease on failure and keep ordinary clinical work separate. Do not grant reporting users access to the site table.

The native preflight test uses a disposable fixture. The application migration creates the empty single-site table. It stores `zone_id`, positive `revision` and `tzdb_version`. The native test simulates a restored revision, verifies refusal on the same physical connection, explicitly restores the fixture through a separate maintenance connection and tests a physical reconnect with a mismatched JVM. Production startup and connection handling are unchanged.

The storage probe takes separate execution counter deltas for Hibernate and the JDBC batch. Prepared preflight queries cannot count towards either set of writes. Both SQL modes are checked as complete sets on the connection.

### Reader baselines

| Test | Synthetic observation |
| --- | --- |
| `MeasurementDaoIntegrationTest.shouldSeparateClinicalOrderFromArrival_whenRepeatedResultsAreFiledLate` | Re-read after clearing the persistence context. A late copy of yesterday’s reading appears in a created-after query but cannot displace today's observation. The history query excludes both endpoints, orders ties by entry time and excludes another patient. |
| `scripts/measurement-whtr-browser-check.js` | Chromium executes the measurement entry script from the JSP. Three date fields retain the local day in both Toronto occurrences of 01:30 and on the Vancouver evening after the spring transition. This check covers manual entry defaults only. |
| `EpsilonReaderBaselineUnitTest` | The legacy PDF contains three readings. Two show the same local 01:30 and one has no observation date. History and graph input expose the first result on the earlier service day. The comparison view preserves 05:30Z and 06:30Z and counts the missing clock. Graph access needs permission to read labs. |
| `CategoryDataDateSearchTypeIntegrationTest` | Repeated provider routes must preserve patient counts and one-report page IDs across a local day boundary. Service and receipt searches have different populations. |
| `MeasurementServiceEndpointTest`, `MeasurementWsEndpointTest`, `DemographicServiceEndpointTest` | CXF exercises REST, SOAP and chart summaries with synthetic DAO inputs. REST keeps observation order. A one-row SOAP page preserves ties at the entry second and omits a denied chart. The summary appends only the selected weight. |
| `MeasurementDecisionHistoryUnitTest`, `RenalDosingObservationJspIntegrationTest` | The rendered renal panel refuses a selected undated weight or creatinine. A one-row DAO response cannot show whether an unselected undated competitor exists. The comparison with a partial day leaves recency unresolved. |
| `CdsLaboratoryImportServiceUnitTest`, `CdsLaboratoryReadServiceUnitTest`, `CdsExportLaboratoryOccurrenceServiceUnitTest`, `CdsExportNativeLaboratoryMultiPatientUnitTest` | Compare structured collection and requisition precision with the generated mirror, enforce patient visibility and compare schema-checked export XML for repeated local times, missing source dates and restricted patient groups. |

These are characterization tests. The PDF and history differences above still require a clinical decision. The graph test inspects the data passed to the renderer. The offline browser checks exercise synthetic markup. Repeat the checks on deployed pages, images and printed results before changing those readers.

### Measurement API on the release branch

[PR #7139](https://github.com/carlos-emr/carlos/pull/7139) added a separate writer to the same measurement columns. The [REST service](https://github.com/carlos-emr/carlos/blob/734491c2023b2518c0716dde3c7465a0b0367571/src/main/java/io/github/carlos_emr/carlos/webserv/rest/MeasurementService.java#L314-L370) accepts epoch milliseconds and rounds down to a whole second. Creation without an observation time uses the current clock. Correction without a replacement time retains the original value. The measurement manager and DAO use the stored observation time when comparing dated retries with current and archived readings.

[PR #6337](https://github.com/carlos-emr/carlos/pull/6337) added paged measurement history. The chart preview requests one result. The history reader requests pages of 50, ordered by observation time, then creation time, then ID, all descending. The late-arrival fixture splits three readings across two pages and checks their IDs. An older observation entered tomorrow follows today’s observation and precedes the original entry from yesterday.

Keep these manual writes distinct from laboratory observations. A matching stored second cannot establish the source, precision or event identity. Before changing this column, test two submissions within one second, a retry after archival, and a correction with no replacement time. Compare patient, row and archive identities as well as the displayed day.

## Consumer review

References use class or file names and line numbers on `release/2026.08` at `489299eb`. Existing tests are starting points. Keep activation blocked until each check in the last column passes.

| Responsible code | Meaning to preserve | Existing test anchors | Required evidence before activation |
| --- | --- | --- | --- |
| `Utilities` 75–121, `upload/handlers/EpsilonHandler` 68–89, `LabService` 160–184 | One upload can become several stored fragments. | `FileUploadCheckTransactionUnitTest` 115, `LabServiceUploadUnitTest` 90 | Map file digest and MSH/PID position to fragment digest and lab ID. Interrupt after PID 1 on web and REST. Prove no partial success or stranded checksum and a clean retry. |
| `parsers/EpsilonHandler` 261, 312, 368, `MessageUploader` 133–216 | MSH-7 is message time, OBR-6 service, OBX-14 observation. | `EpsilonHandlerUnitTest` 160, 217, 229 | Verify the actual parser on intake and replay. Keep offsets, fractions and precision before formatting. Missing service and message times must give a visible outcome. |
| `Hl7textResultsData` 376–486, `LabMeasurementFilingService` 524–541 | Entry time and observation time are independent. | `Hl7textResultsDataUnitTest` 205–223 currently expects a fallback to now | Replace that expectation. Bind the generated measurement ID to validated source coordinates. Keep an unreadable observation unresolved. Preserve filing counts for repeated OBX-5 values. |
| `Hl7textResultsData` 684–733, `LabMeasurementFilingService` 401–464 | A correction replaces a complete set after upload commits. | `LabMeasurementFilingServiceIntegrationTest` 293, 345, 403 | Replay an undated correction after a restart and rematch. Verify the chart and feed, preserve archived links and prevent two active versions or a partial replacement. |
| `Hl7TextInfoDaoImpl` 400–421, `InboxCategoryDao` 264–293 | Service, receipt and acknowledgement use different clocks. | `Hl7TextInfoDaoIntegrationTest` 553, `InboxCategoryDaoUnitTest` 84–94 | Check both date modes across midnight and DST. Match counts, page IDs and ordering without multiplying report rows. |
| `MeasurementDaoImpl` 591–606, `CommonLabTestValues` 470–521, `MeasurementPrint` 128–174 | A report number and test code can refer to several readings. | `CommonLabTestValuesUnitTest` 16–36, `LabDisplayJspRegressionTest` 180–187 | Trace two same-code readings with different times through history, both JSPs and PDF. Keep undated values visible and count graph omissions. |
| `DemographicService` 480–488, `MeasurementWs` 74–93 | Latest by observation differs from created-after retrieval. | `MeasurementWsEndpointTest` 83, 175 | Check REST and SOAP with late arrivals, nulls and partial dates. Preserve exact wire values and expose or explicitly refuse unsupported precision. |
| `CdsLaboratoryImportService` 193–251, `DefaultGenericHandler` 765–767, `CdsExportNativeLaboratoryMapper` 258–264 | Structured CDS results own the imported timing. EPSILON inherits a different restriction check from CDS export. | `CdsLaboratoryImportServiceUnitTest` 351, 476, `CdsExportNativeLaboratoryMapperUnitTest` 254 | Exclude generated mirrors from native backfill. Resolve conflicting restriction markers before exposing derived rows. Prove no restricted copy or cross-patient fallback. |
| `CdsExportNativeLaboratoryMapper` 204–227, 634–641, `DemographicExportAction42Action` 4228–4246 | Native CDS selects readable OBX-14 then OBR-7. Its report-date fallback is export-only. | `CdsExportNativeLaboratoryFeedUnitTest` 214, 237, `CdsExportNativeLaboratoryMultiPatientUnitTest` 199 | Compare captured-source and legacy exports for conflicts, absent clocks, offsets and second-patient selection. Keep fallback provenance separate from clinical observations. |
