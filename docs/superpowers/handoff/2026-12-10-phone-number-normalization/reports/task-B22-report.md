# B22 phone output and structured XTN input

The two PHS/STAR entry points now share structured XTN intake. The upload handler already delegates to the message handler's public init method. Its end-to-end fixture reads an actual temporary MFN file through parse. ADT PID-13 and PID-14 and MFN STF-10 PH/FX use component 1 unchanged when populated, otherwise B5's 5–8 / 12 / empty selection. Staff handling examines every supplied repetition; a fourth repetition is covered. The former MFN substring before the first capital C discarded original text before intake. The component is now delivered intact to B21, including note text. Only checked HAPI and HAPI-wrapped access failures yield an empty component. Unexpected runtime failures propagate. The B21 handler owns the write, notes, preference, archive and transaction. No additional persistence layer is in B22.

Both authorized FHIR patient lookup routes supply native extras in DAO order (date, then ID). The latest row per phone key supplies rank and separate extensions. Existing home/work/email selection and optional profile filters are preserved. Unfiltered CARLOS emits home, work and email. A preferred work line is ranked there. A cell selection leaves every emitted telecom unranked. The shipped DHIR resource_attribute.filter suppresses both work and email, so its Patient sends home alone. Home receives rank 1 only if it is preferred; selecting work or cell leaves home unranked. No participating FHIR mapper has a pre-existing mobile telecom. Rank and E.123 follow the B0 owner decision, independent of verification of the external Ontario guide. A clear preference suppresses legacy fallback. The B20 service shares the same resolution with contexts that have already fetched the native row. The B5 composer displays international and North American numbers, preserves unreadable text and keeps empty telecoms as before. Where a work number has an inline extension it wins over a duplicate separate extension. Contacts with a separate work extension now send that extension through their entity's number accessor.

The OMP QR sender fills XTN-12 from the clinic and patient numbers. The patient mark is removed for transmission without modifying the chart. The REST fetchDays schedule DTO is constructed directly from native home, work and cell columns, which now receive the same display treatment. The normal demographic REST converter uses entity getters. Both SOAP demographic transfers copy entity getter values via Spring BeanUtils. They required no production change for converted records. Tests exercise real H2 persistence, refresh, both SOAP transfers and the REST converter for five input spellings, including a marked number. Separate CXF local-transport checks exercise both service protocols on the wire. No external integration was contacted.

## Red and green evidence

The focused Java 25 launcher `/workspace/work/b22-run` compiled only changed classes/tests into an isolated directory against the worktree classpath and ran JUnit Platform.

* FHIR output initially lacked the home field's separate extension and reported no rank for the singly marked home phone. The real OMP encode/parse round trip included the preference mark in XTN-12. `b22-red.log`.
* The actual ADT update and uploaded MFN both supplied an empty value at the persistence boundary when the structured number was expected. The unclassified runtime exception was swallowed. `b22-red2.log` and `b22-red3.log`. The first ADT fixture lacked its mandatory birth date and was corrected before using this RED.
* The CXF schedule response returned native E.164/RFC 3966 text in JSON. The fourth staff repetition was initially ignored. `b22-red2.log` and `b22-repeat-red.log`.
* The first targeted outbound/receiver/wire suite passed 11/11. FHIR lookup, ADT/MFN, bounded access and H2/REST/SOAP transfer checks then passed 13/13. The additional separate professional contact extension, raw original, actual CXF REST and actual SOAP service checks passed 4/4. `b22-green1.log`, `b22-green2.log`, `b22-final-routes.log`.
* A self-review regression showed that wrapping a readable legacy getter as stored text hid the native E.164 accessors. The clinic and specialist FHIR contact facades now hand out their actual number objects. The updated FHIR suite passed 10/10, including the shipped-profile home/work/cell cases. The first broader Maven run had already compiled the provisional implementation before this final fix and failed that single new check (299 passed, one failure, zero errors/skips). The exact-source rerun follows below.
* The controller's companion B21 handler source was merged onto this extraction in a scratch directory, then compiled with its current intake and entity sources. Four committed receiver cases passed. A fifth scratch case exercised MFN component 1 with a synthetic note and competing structured components, verified the saved specialist number and annotation and captured the complete original and row key at B21's archive boundary. `/workspace/work/b22-combined` and `b22-combined-final.log`. The aggregate Maven run and an ordered integration can independently rerun the committed receiver cases. The additional H2 proof then used B21's committed `b692e1ba995043e76e9cda3cc5ee799fd86aa578` and its `PhoneIntakeIntegrationFixture`. A real ADT matched a persisted chart and a real uploaded MFN passed file validation and reached the specialist DAO. Both tests flushed and cleared the entity manager; fresh DB reads proved XTN 5–8/12, component-1 priority, clear, separate preference, preserved notes and exact originals in the archive. These transactions roll back at the end of each test. The combined set passed 7/7. The two H2 fixtures remain in the isolated combined-proof directory because the B22 implementation branch starts at B21's tested API checkpoint, before that reusable fixture. Reproduce via `/workspace/work/b22-combined`; `/workspace/work/b22-combined-proof/B22CombinedPersistenceTest.java` is the source and `/workspace/work/b22-combined-persistence.log` is the passing output.
* `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check` passes after refreshing the reviewer input's OMP SHA and regenerating the crosswalk. Medication RXO, quantity, unit and dosage projections did not change.

## Source paths

Under `src/main/java/io/github/carlos_emr/carlos`:

* `integration/hl7/handlers/PhsStarHandler.java` (the separate upload class already delegates).
* `commn/hl7/v2/OmpO09Builder.java`.
* `integration/fhir/model/{Patient,Practitioner,Organization}.java`, `integration/fhir/interfaces/ContactInterface.java`, `integration/fhir/manager/OscarFhirResourceManager.java`.
* `commn/model/{Clinic,ProfessionalSpecialist}.java` delegate the FHIR contact-interface number accessors to existing native number methods. The specialist exposes no work phone through its existing FHIR contact facade.
* `phone/PhonePreferenceService.java`.
* `webserv/rest/to/model/AppointmentExtTo.java`.

New regression classes are `FhirPhoneOutputUnitTest`, `OmpO09BuilderPhoneUnitTest`, `PhsStarHandlerXtnUnitTest` and `PhoneReadableOutputIntegrationTest`. CXF wire coverage extends `ScheduleServiceEndpointTest`, `DemographicServiceEndpointTest` and `DemographicWsEndpointTest`. No pre-existing FHIR/HL7 expectations were changed. `docs/cds-spec-review.json` is the authoritative review input. `docs/cds-spec-crosswalk.json` was generated by the repository script. B30 owns shared release bindings and floors.

## Committed source and ongoing gate

B22 is pinned at `425766dc9b58e98cbea9659c3479d442c9fe466c` on `local/phone-normalization-b22`, base `72d1ba43c39`. Direct final FHIR suite 10/10; actual CXF/extra-boundary subset 4/4; combined B21 + B22 real-handler suite including the two H2 tests 7/7. The earlier full lifecycle completed **300 tests, 299 passed, 1 failed, 0 errors, 0 skipped**. Its sole failure was the class compiled before the clinic/specialist accessor fix. Its Surefire XMLs and counts cannot qualify the final source.

Selected suites for both Maven runs: FhirPhoneOutputUnitTest, FhirMessageBuilderIntegrationTest, PatientUnitTest, PractitionerUnitTest, OrganizationUnitTest, CdsLegacyFhirProjectionUnitTest, FhirJsonCompatibilityUnitTest, OmpO09BuilderPhoneUnitTest, OmpO09MedicationUnitTest, PhsStarHandlerXtnUnitTest, PhsStarHandlerXmlBoundaryUnitTest, PhoneReadableOutputIntegrationTest, ScheduleServiceEndpointTest, DemographicServiceEndpointTest, DemographicWsEndpointTest, PhonePreferenceServiceIntegrationTest, ContactPointPhoneUnitTest, XtnPhoneUnitTest. First command `/workspace/work/b22-maven`; final command `/workspace/work/b22-final-maven`; both source the onboarding environment and use `/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false` with those selectors and the test lifecycle. The final command adds `-Dmaven.compiler.useIncrementalCompilation=false` to compile newly changed files by timestamps. It is active in command session **15918**. Log `/workspace/work/b22-final-maven.log`; at handoff the job was queued on the shared build semaphore and **zero final-suite XMLs had been verified**. The controller will supervise and recall the implementer if needed. Confirm both BUILD SUCCESS and the totals in the fresh XMLs before treating this as a passing final Maven gate.

First-run measured source coverage is below. Counts are covered/total for the entire source, not changed-line coverage or a final release floor. The preliminary clinic, specialist and contact-interface bytecode preceded the self-review fix. JaCoCo exec/XML copies and source list are in `/workspace/work/b22-first-coverage-evidence`. First exec SHA-256 `133ddf2df0d8f589fd684c50a2b840d118af5485dd1844039f180d00db1ff76b`. First XML SHA-256 `c59b6f5531f440953fa9920b53c3a029bd859b93ec010f553aa3a1a71c789fe1`. After the final gate, `/workspace/work/b22-coverage` captures fresh evidence from target/jacoco.exec. The final abstract interface has no executable instructions.

| Source | Lines | Branches |
|---|---:|---:|
| Patient | 93/151 | 39/52 |
| Practitioner | 67/109 | 30/44 |
| Organization | 40/63 | 7/12 |
| main PhsStarHandler | 165/659 | 50/259 |
| ContactInterface (pre-fix) | 2/2 | none |
| AppointmentExtTo | 38/80 | 1/6 |
| OmpO09Builder | 240/255 | 152/168 |
| OscarFhirResourceManager | 31/148 | 7/66 |
| PhonePreferenceService | 32/37 | 12/22 |
| ProfessionalSpecialist (pre-fix) | 27/266 | 2/102 |
| Clinic (pre-fix) | 32/95 | 0/12 |

Self-review covered typed accessors, native preference ordering and ambiguity, extension precedence, both FHIR profiles, bounded HAPI exceptions, missing/extra STF repetitions, the upload delegation, the actual database-backed B21 note/archive boundary, entity-backed and native-column REST output and both SOAP transfers. No workflows or shared coverage/binding manifests were edited. The pre-existing OMP medication tests produced an untracked HAPI id_file; it was moved into scratch after the first run.

The final corrected-source run passed 300/300 with no skips. The measured JaCoCo XML SHA256 is `29f793983dd34be832bfaad2233a9e242d07e6ca8d03897c4e79c82d5bfb4e81`.
