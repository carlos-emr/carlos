# Chart export with synthetic records

The CLI Spring configuration ran the capture readers, sealed row replay, summary and print generation and CDS 5.2 XML validation on disposable MariaDB databases. This exercise covers the Reports path. It does not test archive delivery or browser interaction.

The packages came from carlos-forms at `c9ded8d` and carlos-forms-rourke at `bc01d53`. All 61 were available. Of these, 28 supply paper and 33 use ordered questions and answers. Only fictional records and test approvals were used.

Ontario generated 51 summaries and 51 prints. BC generated 58 summaries and 58 prints. Both XML files validated. No matching record was refused for the authorized author. A separate run with a different author refused formInvoice with `NOT_AUTHORIZED` and kept its data summary.

An absent table means that province has no such table in its migrated schema, so no record could be seeded. Rourke 2017 and 2020 each printed four guide pages in both runs.

| Package | Table | Paper | Ontario | BC |
|---|---|---|---|---|
| 2minwalk | form2MinWalk | Answers | Printed | Printed |
| adfv2 | formAdfV2 | Answers | Printed | Printed |
| alpha | formAlpha | Answers | Printed | Printed |
| annual | formAnnual | Layout | Printed | Printed |
| annual-v2 | formAnnualV2 | Answers | Printed | Printed |
| bc-ar | formBCAR | Layout | Absent table | Printed |
| bc-ar-2007 | formBCAR2007 | Layout | Absent table | Printed |
| bc-ar-2012 | formBCAR2012 | Layout | Absent table | Printed |
| bc-ar-2020 | formBCAR2020 | Layout | Printed | Printed |
| bc-birth-sum-2008 | formBCBirthSumMo2008 | Layout | Absent table | Printed |
| bc-inr | formBCINR | Answers | Absent table | Printed |
| bc-labourbirth | formBCBirthSumMo | Layout | Absent table | Printed |
| bc-newborn | formBCNewBorn | Layout | Absent table | Printed |
| bc-newborn-2008 | formBCNewBorn2008 | Layout | Absent table | Printed |
| bc-wcb | wcb | Answers | Absent table | Printed |
| bpmh | formBPMH | Layout | Printed | Printed |
| caregiver | formCaregiver | Answers | Printed | Printed |
| caregiver-sf36 | formSF36Caregiver | Answers | Printed | Printed |
| cesd | formCESD | Answers | Printed | Printed |
| chart-checklist | formBCClientChartChecklist | Answers | Absent table | Printed |
| chf | formchf | Answers | Printed | Printed |
| cost-questionnaire | formCostQuestionnaire | Answers | Printed | Printed |
| counseling | formCounseling | Layout | Printed | Printed |
| falls-history | formFalls | Answers | Printed | Printed |
| fdi-disability | formLateLifeFDIDisability | Answers | Printed | Printed |
| fdi-function | formLateLifeFDIFunction | Answers | Printed | Printed |
| grip-strength | formGripStrength | Answers | Printed | Printed |
| growth-0-36m | formGrowth0_36 | Layout | Printed | Printed |
| growth-charts | formGrowthChart | Layout | Printed | Printed |
| health-passport | formBCHP | Layout | Printed | Printed |
| home-fast | formHomeFalls | Answers | Printed | Printed |
| immunallergies | formImmunAllergy | Answers | Printed | Printed |
| intake-information | formIntakeInfo | Answers | Printed | Printed |
| internet-access | formInternetAccess | Answers | Printed | Printed |
| invoice | formInvoice | Layout | Printed | Printed |
| lab-req | formLabReq | Layout | Printed | Printed |
| lab-req-2007 | formLabReq07 | Layout | Printed | Absent table |
| lab-req-2010 | formLabReq10 | Layout | Printed | Absent table |
| letterhead | formConsult | Answers | Printed | Printed |
| mental-health | formMentalHealth | Layout | Printed | Printed |
| mental-health-form1 | formMentalHealthForm1 | Layout | Printed | Printed |
| mental-health-form14 | formMentalHealthForm14 | Layout | Printed | Printed |
| mental-health-form42 | formMentalHealthForm42 | Layout | Printed | Printed |
| mmse | formMMSE | Answers | Printed | Printed |
| pall-care | formPalliativeCare | Answers | Printed | Printed |
| perimenopausal | formPeriMenopausal | Answers | Printed | Printed |
| position-hazard | formPositionHazard | Layout | Printed | Absent table |
| rh-immune-globulin | formRhImmuneGlobulin | Answers | Printed | Printed |
| risk-assessment | formSelfAdministered | Answers | Printed | Printed |
| rourke-2000 | formRourke | Layout | Printed | Printed |
| rourke-2006 | formRourke2006 | Layout | Printed | Printed |
| rourke-2009 | formRourke2009 | Layout | Printed | Printed |
| rourke-2017 | formRourke2017 | Layout | Printed | Printed |
| rourke-2020 | formRourke2020 | Layout | Printed | Printed |
| satisfaction-scale | formSatisfactionScale | Answers | Printed | Printed |
| self-assessment | formSelfAssessment | Answers | Printed | Printed |
| self-efficacy | formSelfEfficacy | Answers | Printed | Printed |
| self-management | formSelfManagement | Answers | Printed | Printed |
| sf36 | formSF36 | Answers | Printed | Printed |
| treatment-preference | formTreatmentPref | Answers | Printed | Printed |
| vascular-tracker | formVTForm | Answers | Printed | Printed |

## Follow-up verification

Both provincial runs also recovered FHIR answers from every generated summary (51 Ontario, 58 BC). All five Rourke packages printed in both provinces. The 2000 edition selects the answers sheet. The 2006, 2009, 2017 and 2020 editions select their four guide sheets, excluding growth charts. The BC guide pages for 2017 and 2020 matched the release renderer at 135 dpi.

The browser screenshots use JSP output from embedded Tomcat with synthetic patient sets, provider, clinic, form and categories. Chromium used the application JavaScript with a simulated job-history response. No live web job or clinical data was used.

## All 61 packages on both test schemas

For the expanded run I copied the two disposable databases, copied just the empty definitions of the missing tables from the other province, and added one fictional saved record per form. The missing tables in the matrix above still apply to stock installations. The test made no product migration. Both runs used the packages from carlos-forms at `c9ded8d` and carlos-forms-rourke at `0358a9f`, including its draft XML mapping. Each of the 61 packages in the matrix printed in both expanded runs.

| Schema | Summaries | Embedded FHIR responses recovered | Prints | Refused | Validated report entries |
|---|---:|---:|---:|---:|---:|
| Ontario | 51 | 51 | 51 | 0 | 102 |
| BC | 58 | 58 | 58 | 0 | 116 |
| Ontario with 10 additional empty tables | 61 | 61 | 61 | 0 | 122 |
| BC with 3 additional empty tables | 61 | 61 | 61 | 0 | 122 |

These were component tests with synthetic grants using the CLI Spring configuration. The separate refusal case and the page comparison above are independent of these counts. XML validation checks the CDS chart structure. It does not establish clinical correctness or equivalence to either legacy export.

## Screenshots

[Chart export](patient.png) · [Patient sets](demographicCdsExport.png) · [Clinic settings](cdsExportSettings.png) · [Export forms](export-forms.png) · [Fictional printed sheet](layout.png) · [Ordered answers](answers.png)

## Scoped comparison with the legacy chart exporter

The same synthetic demographic number, names, sex, birth date, patient status, official language and primary provider went to both writers in each province. The legacy chart action used its test fixture with an empty document list. The new writer used the captured encounter-form rows from the stock provincial tests. The comparison inspected all XML leaf values and attributes outside Reports and counted report entries and document references.

| Province | Matching non-report fields | Legacy Reports | Current Reports | Current contents |
|---|---:|---:|---:|---|
| Ontario | 13 of 13 | 0 | 102 | 51 summary PDFs with FHIR and 51 printed forms |
| BC | 13 of 13 | 0 | 116 | 58 summary PDFs with FHIR and 58 printed forms |

Every added entry has its own file reference. The additional content consists of the summaries of captured form data and the separate latest-version print for each form. The comparison did not exercise other clinical categories, uploaded report files, identical full data sources, or complete archive contents. It cannot justify removing the legacy path. The independent [2009 XML comparison](https://github.com/carlos-emr/carlos-forms-rourke/blob/0358a9f3582edd044efa4c97570d55a543beb3f1/README.md#2009-xml-review) also has unresolved differences.

## Installed browser and CLI

The repository's installed test ran on Ubuntu 26.04 with the pinned CLI, the CARLOS WAR from `17b035c6caa`, an isolated Ontario database and synthetic records. Both the CLI and authenticated Chromium browser produced independently decrypted certificate deliveries. The independent oracle confirmed 129 facts and exercised 21 schema-valid mutations for each delivery. The fixture verified the two ledger entries, matching compatibility digests, source values and retirement of the temporary CLI authorizations.

The additional fresh setup test ran the updated setup helper and a repackaged WAR containing the corrected pages from `03eafba2d88` on another fresh Ontario database. It used the same compiled application, an administrator login over TLS and no prewritten export policy. Both POST forms had one CSRF token. The test saved clinic settings, opened Export forms, checked the patient fragment, submitted one synthetic chart and verified one processed patient and zero held. It downloaded the AES-protected package, requested the password separately and opened the inner ZIP. It did not install the complete CARLOS Debian package through debconf.

[Clinic settings](live-clinic.png) · [Prefilled chart](live-patient.png) · [Completed job](live-ready.png)

The installed screenshots hide the submission and job identifiers. No passwords, keys, clinical data or form artwork are included.

## Downloaded archives at 1c9f3a94524

![Chart archive results with synthetic data](downloads.png)

The [paired clinical comparison](https://github.com/carlos-emr/carlos/blob/1c9f3a945242f2cfde3d6a6de417c2e0f96c3bf9/docs/cds-chart-comparison.md)
ran again on an incrementally compiled WAR at `1c9f3a94524`. The SHA-256 of the WAR was
`f1f5b5ebb87ba25dd27fd5d363d1376b94f821bab6f10e910a4c282621e441af`.
Both stock provinces matched the comparison for all 15 shared clinical sections,
including the native document and the inline hospital report. The [tracked comparison
runner](https://github.com/carlos-emr/carlos/blob/1c9f3a945242f2cfde3d6a6de417c2e0f96c3bf9/scripts/ci/compare-cds-chart-exports.py)
ran without intervention. The following two additional exercises used separate, disposable
fixtures and the same WAR.

**With installed forms.** The site generation used the 56 general packages at
`c9ded8d` and five rebuilt Rourke packages at `3b32da6`, including 2009 version 3.0.5.
The test supplied synthetic permissions and source inventory, with one invented record
per available table. The legacy single-patient form ran through the authenticated TLS
session with every clinical section selected. The installed CLI submitted the transfer
to the web worker and downloaded the encrypted result. The test recipient recovered
the ZIP. We checked the XML report references, opened each distinct PDF, read the embedded
QuestionnaireResponse in each summary and matched the package name, edition, release
and manifest SHA-256 against the installed generation. The exact sets of questionnaires
matched the printed rows in the stock schema matrix above.

| Province | Legacy reports | CDS 5.2 reports | Summary pages | Printed pages | FHIR responses | Encrypted bytes |
|---|---:|---:|---:|---:|---:|---:|
| Ontario | 2 | 104 | 150 | 189 | 51 | 20,269,016 |
| BC | 2 | 118 | 223 | 221 | 58 | 40,768,318 |

There were no missing, repeated or orphan PDF references. Apart from the additional
form reports, the same field paths had the same comparison outcomes as the original
text test. Neither database needed extra tables. The original legacy transfer supplied
no PDFs for the forms on these fixtures.

The initial Ontario run exhausted a 3 GiB container during capture. The job reached
READY after increasing the container limit and restarting Tomcat. Its multi-form archive
exceeded the single-document test recipient's 2 MiB limit. The two reported clean runs
used 5 GiB runtime containers, the same 1536 MiB web heap, and a separate recipient
fixture with a 96 MiB limit. The application and the repository's single-document
test retain their original limits.

**Binary hospital report.** A second variant supplied the three-page test PDF from
`src/test/resources/pdf/unicode-clinical-print.pdf` in the existing synthetic HRM binary
message. Both provinces preserved all 21,434 bytes, comparing the original with both the
decoded legacy XML content and the file referenced by the current chart. In each
province 120 fields were equal, 52 changed, 50 appeared only in the old XML and 143
only in the new. Compared with the text test, one common content field became a legacy
media field and a new relative path.

These are single-patient tests of native charts. They do not establish paired parity
for imported charts or bulk selection. Clinical interpretation and permission changes
still require review. The stand-alone 2009 XML comparison and package release remain
separate retirement conditions.
