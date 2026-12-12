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
