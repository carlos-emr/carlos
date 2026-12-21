# Clean-Room Functional Specification: Track 2 Batch 10b — OntarioMD OLIS FHIR R4 & HL7 v2.5.1 Parser, Normalization, `OLIS_HL7` Display Handler, Version Chaining & Clinical Inbox Integration

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-10b`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.olis.parser`, `io.github.carlos_emr.carlos.integration.olis.ingest`, and `io.github.carlos_emr.carlos.lab.ca.all.parsers` (`OlisHl7DisplayHandler`)
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Ontario Laboratories Information System (OLIS) [ON] v4.4 Final* (`PCON-2024-02`)
  - Ontario Health *OLIS HL7 FHIR Implementation Guide — Provider Query* (`v2.0.2 Final` / `v2.0.1 Final`, FHIR R4.0.1)
  - Ontario Health *OLIS Interface Specification* (`Version R01.32`, HL7 v2.5.1 `RSP^K11` / `ORU^R01` + OLIS Z-segments `ZBR`, `ZPD`, `ZPR`, `ZRP`, `ZBX`, `ZCT`, `NTE`)
  - CARLOS / OSCAR 19 Lab Storage, Inbox Routing, CDS-S Export & Consultation Attachment (`#857`) Compatibility Contracts
- **License Header Requirement:** Every newly created Track 2 Java, XML, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Any pre-existing file modified for registration or wiring MUST preserve its existing copyright and license header verbatim.

---

## 1. Scope & Purpose

Batch 10b implements the clean-room parsing, normalization, version chaining, display-handler registration, and clinical inbox persistence pipeline for both OLIS FHIR R4 (`Bundle` of `DiagnosticReport`/`Observation`/`ServiceRequest`/`Specimen`/`Patient`/`Practitioner`/`Organization`/`Encounter`/`OperationOutcome`) and OLIS HL7 v2.5.1 `R01.32` (`RSP^K11` / `ORU^R01`) laboratory results.

It guarantees 100% backward compatibility with historical OSCAR 19 migrated OLIS records (`hl7TextMessage.type = 'OLIS_HL7'`, `providerLabRouting.lab_type = 'HL7'`, `patientLabRouting.lab_type = 'HL7'`, `hl7TextInfo`, `measurements` / `measurementsExt` `olis_status`) and CARLOS consultation/eForm lab attachments (`LabAttachmentReference`).

### Out of Scope for Batch 10b
- Outbound FHIR/SOAP transport, vault, nomenclature loader, and schema migration (delivered in Batch 10a).
- Patient OLIS Search UI, Polling Admin UI, PDF composer, ModSecurity rules, and full Stage 4 conformance suite (delivered in Batch 10c).

---

## 2. External Contracts

### 2.1 Canonical Normalized Lab Model (`OlisNormalizedReport`)
Define immutable Java 25 record/DTO structures under `io.github.carlos_emr.carlos.integration.olis.parser` representing a parsed OLIS laboratory report from either FHIR R4 or HL7 v2.5.1:
- **Report Identity & Version Keys:** `placerGroupNumber` (`ORC-4` / `DiagnosticReport.identifier`), `fillerOrderNumber` (`OBR-3`), `accessionNumber`, `reportStatus` (`REGISTERED`, `PRELIMINARY`, `PARTIAL`, `FINAL`, `AMENDED`, `CORRECTED`, `CANCELLED`), `issuedTimestamp`, `lastUpdatedTimestamp`, `sourceTransport` (`FHIR_R4` | `HL7_SOAP`).
- **Patient Snapshot:** `hin`, `hinVersion`, `mrn`, `mrnAssigningAuthority`, `lastName`, `firstName`, `middleName`, `dob`, `sex`, `patientLevelBlocked` (boolean).
- **Practitioners & Organizations:** `orderingProvider`, `attendingProvider`, `admittingProvider`, `copiedToProviders`, `reportingLab`, `performingLab`, `collectingLab`, `destinationLab`, `orderingFacility`.
- **Test Requests (OBR / `ServiceRequest`) & Specimens:** `requestCode` (`TR*` or LOINC), `requestName` (translated via `OlisNomenclatureLoaderService` when available), `specimenCollectedAt`, `specimenReceivedAt`, `specimenType`, `specimenSourceSite`, `testRequestBlocked` (boolean), `requestNotes`.
- **Observations (OBX / `Observation`):** `observationCode` (LOINC), `observationName`, `valueType` (`NM`, `ST`, `TX`, `FT`, `CE`, `CWE`, `SN`, `ED`), `value`, `units`, `referenceRange`, `abnormalFlag` (`N`, `A`, `AA`, `H`, `HH`, `L`, `LL`, `AB`, `CR`, `*`), `resultStatus` (`P`, `F`, `C`, `X`, `I`, `R`, `W`), `observationTimestamp`, `performingLabName`, `blocked` (boolean), `sensitiveOverride` (boolean), `childObservations` (for microbiology susceptibility/organism hierarchies), `observationNotes`.
- **Consent & Warning Metadata:** `consentWarnings` (`320`, `920`, canonical warning text), `containsBlockedData` (boolean), `overrideApplied` (boolean).

### 2.2 Clean-Room FHIR R4 Bundle Parser (`OlisFhirBundleParser`)
1. Parse FHIR R4 JSON/XML `Bundle` payloads using `FhirContext.forR4()` (`hapi-fhir-structures-r4:8.12.1`) with strict payload size guard (≤ 4 MiB per page) and hardened parser settings (no external DTD/entity resolution on XML input).
2. Resolve internal `Bundle.entry` references (`fullUrl` and `ResourceType/id`) and contained resources cleanly for:
   - `DiagnosticReport` → report header, status, issued timestamp, category/discipline, `basedOn` (`ServiceRequest`), `result` (`Observation`), `specimen` (`Specimen`), `subject` (`Patient`), `performer` (`Organization`/`Practitioner`).
   - `ServiceRequest` → test request code, Placer Group / requisition identifier, ordering practitioner, and **Test Request Level Block** extension (`boolean true` → `testRequestBlocked = true`).
   - `Observation` + microbiology `hasMember` child `Observation`s → value (`valueQuantity`, `valueString`, `valueCodeableConcept`, `valueRange`, `valueRatio`, `dataAbsentReason`), reference range, interpretation (`AB`/`CR`/`H`/`HH`/`L`/`LL`/`A`/`AA`), status, notes, and `performingLab`.
   - `OperationOutcome` entries → extract OLIS warning codes **`320`** and **`920`** (as well as other server warnings/diagnostics) without throwing on non-fatal warning outcomes.
3. Provide a deterministic **`OlisFhirToHl7Converter`** that serializes a `OlisNormalizedReport` obtained via FHIR R4 into a well-formed, standards-compliant HL7 v2.5.1 `ORU^R01` (`OLIS_HL7`) ER7 message (preserving Placer Group Number, Filler Order Number, LOINC/TR codes, abnormal flags, `NTE` comments, specimen timestamps, reporting/performing labs, and consent-override/blocked indicators) so clinician-imported FHIR R4 results persist and render identically to HL7-polled and historical OSCAR 19 `OLIS_HL7` records!

### 2.3 Clean-Room HL7 v2.5.1 `R01.32` Parser (`OlisHl7v251ResponseParser`)
1. Parse OLIS HL7 v2.5.1 `RSP^K11` query responses and `ORU^R01` messages using HAPI HL7 v2.5.1 (`ca.uhn.hapi:hapi-structures-v251:2.6.0`) with strict size bounds and `NoValidation` / custom safe `ModelClassFactory` so OLIS custom Z-segments (`ZBR`, `ZPD`, `ZPR`, `ZRP`, `ZBX`, `ZCT`) parse cleanly without runtime failure.
2. Extract:
   - `MSA` / `QAK` / `ERR` acknowledgement and error/warning codes (including OLIS `320` test-request block, `920` patient block, and `DSC` continuation pointer for multi-page `Z04`/`Z06` polling).
   - `PID`, `PV1`, `ORC` (Placer Group Number `ORC-4`, ordering provider `ORC-12`), `OBR` (Filler Order Number `OBR-3`, universal service ID `OBR-4`, specimen timestamps `OBR-7`/`OBR-14`, ordering/CC providers `OBR-16`/`OBR-28`, result status `OBR-25`), `OBX` (value type, LOINC, value, units, reference range, abnormal flags `OBX-8`, status `OBX-11`, timestamp `OBX-14`, performing org `OBX-15`/`OBX-23`), `NTE` comments at PID/OBR/OBX levels.
   - OLIS Z-segments: `ZBR` (specimen collection/performing/reporting lab routing), `ZPD` (patient-level consent/block flags), `ZPR` (practitioner extensions), `ZRP` (reporting facility), `ZBX` (extended observation / test-level block / microbiology hierarchy), `ZCT` (collection/transfer metadata).
3. Handle HL7 escape sequences cleanly (`\F\` → `|`, `\S\` → `^`, `\T\` → `&`, `\R\` → `~`, `\E\` → `\`, `\.br\` → `<br />` per `MessageHandler` line-break contract).

### 2.4 Clean-Room `OLIS_HL7` Display Handler & `message_config.xml` Registration
1. Implement **`io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler`** implementing `io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler`:
   - MUST live under `io.github.carlos_emr.carlos.lab.ca.all.parsers` (explicitly NOT under `lab.ca.all.upload.*`) and provide a **public no-arg constructor** (enforced by `FactoryUnitTest`).
   - MUST never return `null` from `getMsgType()` (returns `"OLIS_HL7"`), `getPatientName()`, `getHeaders()`, or comment/result accessors.
   - MUST accurately implement `isOBXAbnormal(int, int)` (recognizing `A`, `AA`, `H`, `HH`, `L`, `LL`, `AB`, `CR`, `*`, and respecting `MessageHandler.isAbnormalFlag`), `getOBXAbnormalFlag(int, int)`, `isTestResultBlocked(int, int)` (honoring OLIS blocked-result indicators from `ZPD`/`ZBX`/`OBX`), `getOrderStatus()`, `getOBXFinalResultCount()`, `getFillerOrderNumber()`, `getAccessionNum()`, `getNteForPID()`, `getNteForOBX(int, int)`, and `getHealthNumVersion()`.
   - MUST safely parse both newly ingested `OLIS_HL7` messages (from FHIR R4 conversion or HL7 v2.5.1 polling) AND historical OSCAR 19 `OLIS_HL7` messages stored in `hl7TextMessage`.
   - MUST support optional `OlisNomenclatureLoaderService` name enrichment when available while degrading gracefully (zero Spring context failure in standalone unit tests!) when only raw HL7 text is present.
2. Register in `src/main/resources/io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml`:
   ```xml
   <handler name="OLIS_HL7" className="io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler"/>
   ```
3. Update `io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory` so `OLIS_HL7` (like `CARLOS-CDS` and `ExcellerisON`) is protected against stale admin `LAB_TYPES` overrides and never silently degrades to `DefaultGenericHandler`.
4. Verify `FactoryUnitTest`, `Jdom2SecurityUnitTest`, `CdsExportImplementationIdentityServiceUnitTest`, and `CdsRulesetFingerprintUnitTest` all pass!

### 2.5 OSCAR 19-Compatible Storage, Version Chaining & Clinical Inbox Ingestion (`OlisInboxIngestionService`)
1. **Mandatory OSCAR 19 Storage & Routing Invariants (NEVER violate):**
   - Persist raw/canonical HL7 payload in **`Hl7TextMessage`** with **`type = "OLIS_HL7"`** (Base64 UTF-8 encoded HL7 text).
   - Persist **`Hl7TextInfo`** with `labNumber = hl7TextMessage.getId()`, `resultStatus = "A"` when any current observation is abnormal/critical (`MessageHandler.hasCurrentAbnormalResult(handler)`), `obrDate`, `accessionNumber`, `fillerOrderNum`, `sendingFacility`, `discipline`, `finalResultCount`, and preserved label history.
   - Persist **`ProviderLabRoutingInfo`** with **`lab_type = "HL7"`** (`ProviderLabRoutingDao.LAB_TYPE.HL7`, NEVER `"OLIS_HL7"`) so OLIS labs appear seamlessly in the clinical inbox (`InboxViewModelAssembler`).
   - Persist **`PatientLabRouting`** with **`lab_type = "HL7"`** (NEVER `"OLIS_HL7"`) so `#857` `LabAttachmentReference` (`SOURCES = {"HL7", "MDS", "CML", "BCP"}`) attaches OLIS labs cleanly to consultations and eForms!
2. **Placer Group / Order Version Chaining & Unsigned Reopening:**
   - Group multi-version updates sharing the same Placer Group Number / Filler Order Number (`accessionNumber` / `fillerOrderNum`) so clinical viewers display full version history (`Preliminary → Final → Amended/Corrected → Cancelled`) without overwriting or deleting prior versions.
   - When an amended (`C`), corrected, or cancelled (`X`) version arrives for an already-acknowledged (`A`) lab routed to a provider, ensure the new version routes cleanly as unread/new (`N`) in `providerLabRouting` so clinicians never miss an amendment or cancellation!
3. **Idempotent Deduplication:**
   - Compute deterministic content fingerprint (SHA-256 of canonical normalized report / HL7 body + Placer Group + Filler Order + status + observation set) to prevent duplicate `Hl7TextMessage` / `Hl7TextInfo` / `ProviderLabRoutingInfo` rows on repeated `Z04`/`Z06` polls or repeated clinician imports.
4. **Measurement Mapping & CDS Export (`olis_status`):**
   - Map discrete normalized observations to CARLOS `Measurement` + `MeasurementsExt` rows (preserving `lab_no`, `identifier`, `name`, `comments`, `abnormal`, `olis_status`, `other_id` keys expected by `Hl7textResultsData` and `DemographicExportAction42Action` CDS export).
   - Never persist raw blocked observation values when an observation is blocked without override; when imported via clinician consent override, record sensitive-override metadata cleanly so the viewer and PDF composer flag it as sensitive.

---

## 3. Behavioral Requirements

1. **Critical & Abnormal Highlighting:** Distinguish `CR` (critically abnormal) and `AB` / `HH` / `LL` / `H` / `L` / `A` / `AA` (abnormal) in `OlisNormalizedReport` and `OlisHl7DisplayHandler`; cancelled (`X`) and preliminary (`P`) results MUST NOT falsely mark an entire report as final.
2. **Microbiology Hierarchies:** Preserve organism → antimicrobial susceptibility parent/child observation trees from both FHIR `Observation.hasMember` and HL7 `OBX-4` sub-IDs / `ZBX` groupings.
3. **Null-Safe Graceful Degradation:** Malformed optional fields (missing middle name, missing reference range, missing units, partial dates `YYYY` / `YYYY-MM`, empty `NTE`) MUST parse without `NullPointerException` or `DateTimeParseException`.
4. **Zero-Network Offline Parsing:** Every parser, converter, display handler, and ingestion unit test MUST run 100% offline.

---

## 4. Security & Privacy

1. **Zero PHI in Logs or Exceptions:** Parser errors and malformed-message exceptions MUST include only structural segment/path codes and fixed diagnostic messages — never raw HL7 segments, patient names, HINs, or observation values (`#6737`).
2. **XXE & Memory Exhaustion Defense (`#6494`):** Enforce strict size ceilings before parsing XML/JSON/HL7 inputs and disable DTD/external entity resolution on any XML FHIR or HL7-XML parser.
3. **Blocked Data Isolation:** When `isTestResultBlocked(obr, obx)` is `true`, mask/withhold restricted result text per OntarioMD OLIS confidentiality rules until an explicit audited consent override occurs.
4. **Static Analysis Cleanliness:** Zero Checkstyle violations, zero SpotBugs/Find Security Bugs warnings, zero Semgrep SAST alerts.

---

## 5. Acceptance Criteria

1. `OlisFhirBundleParser`, `OlisFhirToHl7Converter`, and `OlisHl7v251ResponseParser` parse and normalize positive and negative FHIR R4 (`ca.on.oh-olis`) and HL7 v2.5.1 `R01.32` payloads including microbiology hierarchies, `320`/`920` consent warnings, `ZBR`/`ZPD`/`ZPR`/`ZRP`/`ZBX`/`NTE` segments, and `DSC` continuation pointers.
2. `OlisHl7DisplayHandler` is registered for `OLIS_HL7` in `src/main/resources/io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml`, protected in `Factory.java`, and passes `FactoryUnitTest`, `Jdom2SecurityUnitTest`, `CdsExportImplementationIdentityServiceUnitTest`, and `CdsRulesetFingerprintUnitTest`.
3. `OlisInboxIngestionService` persists `hl7TextMessage.type = "OLIS_HL7"` while routing **`providerLabRouting.lab_type = "HL7"`** and **`patientLabRouting.lab_type = "HL7"`**, verifies `LabAttachmentReference.stored("HL7", labNo)` compatibility (`#857`), handles Placer Group/Order version chaining + amended/cancelled unread resurfacing, and prevents duplicate ingestion.
4. All `Batch10bCharacterizationTest` tests and new Batch 10b BDD JUnit 5 tests pass offline (`mvn -B -ntp -o test`).
5. Every newly created file carries `SPDX-License-Identifier: AGPL-3.0-or-later`, and every modified pre-existing file preserves its existing header verbatim.
