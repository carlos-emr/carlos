<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Chart export with synthetic records

## Ubuntu 26.04 installation and first browser export

We built a local test Deb from the clean `3241264a985` WAR and ran the interactive
debconf installer for Ontario. The test used a synthetic address index, omitted
DrugRef and the eForm renderer and used no demo or clinic records. The CLI was a
local integration of the 1.6.2 source pin `5981350` and [draft #65](https://github.com/carlos-emr/carlos-ctl/pull/65).
Neither package is a release.

The installer reported `CDS_SETUP_READY` with two independent keys, private storage
and the host time zone. The container lacked a running systemd manager. The
migration command could not confirm service state and the install remained
incomplete. We ran the installed `carlos-ctl finish-install --boot` recovery
command, verified all 158 Flyway entries and 532 tables, then started nginx and
the packaged Tomcat launcher with its normal service account and preflight checks.
Both keys stayed unchanged. Repeating setup repair also preserved the properties
file byte for byte. A normal systemd boot remains unverified.

The operator completed first sign-in in Chromium, enabled password-only delivery
and added one fictional patient. The chart's **Export** button prefilled that
patient. The default selection of 16 categories required `_lab_sensitive`, which
the new administrator lacked. The application refused submission with HTTP 403
and created no job. No permissions were changed.

For a transfer excluding laboratory results we cleared just that category, kept
**Reports** selected and submitted again. The job processed one chart and held
zero. The browser downloaded an encrypted ZIP and retrieved the password
separately. The checker read every entry in the inner ZIP.

![Ready status for the synthetic transfer](installed-setup.png)

We then applied only the two language bundles from `94e52128caa` to the
disposable application. The default refusal still left all 16 categories selected
and the job count unchanged. The 15-category transfer, password and download
checks passed again from that screen. Both languages fit at 375 and 1280 px.

| English at 375 px | French at 375 px |
| --- | --- |
| ![English category choices](categories-en.png) | ![French category choices](categories-fr.png) |

All 2,786 CLI tests passed across the paired integration run and its follow-up.
The first run passed 2,782 tests using MariaDB 11.8.6 and CARLOS's
current generated preflight data. Three application tests required the installed
webapp and one required a migrated schema. All four passed with those inputs.

## Installed comparison after release integration

The [CARLOS draft](https://github.com/carlos-emr/carlos/pull/7676) at `910eb1d962c`
ran on fresh Ontario and BC databases with the same 61 test-approved packages as
the earlier installed run at `999f1bf1430`. Both tests used an active-only roster
with one active and one inactive chart. Both writers exported only the active chart.
The clean WAR SHA-256 was `d567187d266bba430c51b620e5a431c1e9572022e52d99600359cf6499efdc9d`.

| Stock schema | Summaries | Latest prints | Print pages | Embedded FHIR responses | Form refusals |
| --- | ---: | ---: | ---: | ---: | ---: |
| Ontario | 51 | 51 | 190 | 51 | 0 |
| BC | 58 | 58 | 222 | 58 | 0 |

The [form matrix](#form-matrix) lists which tables exist on each schema.
Every printed form retained its page count. In all 412 pages at 135 dpi,
only the print date changed. The comparison checked that exactly one date
changed per page and that every changed pixel was inside its bounds. All
109 FHIR responses matched the previous build byte for byte within each province.
Of 48 forms common to the two provinces, 47 FHIR responses matched across
provinces. The 2009 fixture used a different edit time in each database. Only
`authored` differed. BC's summary also included all 288 BC-specific field labels.

The non-form chart comparison reproduced 121 equal fields, 52 changed fields,
49 legacy-only fields and 142 current-only fields in each province. See
[the explanations and remaining decisions](https://github.com/carlos-emr/carlos/blob/910eb1d962c6228dcf96226f429d7300745da50e/docs/cds-chart-comparison.md).
The three commands there cover the native, imported and active-roster fixtures.
The installed package, linked-record and saved-set comparisons used additional
synthetic fixtures.

Chromium also downloaded PDF, FHIR and draft XML for one synthetic patient and a
two-member set in both provinces. The [screening results](#browser-downloads-of-individual-forms)
were unchanged. The [eight-pair review](https://github.com/carlos-emr/carlos-forms-rourke/blob/1ac60b90ec89458403d346d07120004c770493d6/docs/2009-clinical-review.md#repeat-the-eight-pairs)
still finds 227 differences. Clinical review and a clinic package release remain open.

Two separate installations exercised initial setup with the installer helper
and the companion CLI. In each province the CLI detected missing setup and
preserved both generated keys and the configuration on repair. A test
administrator enabled delivery in Chromium. The patient chart’s Export button
opened the correct prefilled form. All six jobs across the two provinces completed
with zero holds. The password ZIP opened with the separately retrieved password
and every entry was readable. Certificate and acknowledged unprotected delivery
both enabled download and withheld the password control. This exercise did
not include a full interactive Debian installation.

The [roster](on-active.png), [mobile controls](delivery-phone.png) and
[desktop controls](delivery-desktop.png) matched across provinces. The form
screen below shows the updated explanation of absent XML elements.

![Standalone export for the synthetic patient set](on-outside.png)

## Form matrix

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

## Installed exports and required elements

These Chromium screenshots show a synthetic clinic using the administrator and
provider screens. The submission key is hidden. No patient chart, answers, clinical
artwork or download credentials appear in the screenshots.

[Active-only provider roster](on-active.png) · [Standalone form and two-member set](on-outside.png) · [Password delivery](setup-ready.png)

The chart comparison used a disposable Ubuntu 26.04 environment with Java 25,
Tomcat 11 and MariaDB 11.8. The command package came from
[carlos-ctl #65](https://github.com/carlos-emr/carlos-ctl/pull/65) at `8cf21ee`.
The following manual-page commit changes no behavior.

### Earlier controls

At CARLOS `f4a262f16cb` and Rourke `f4b43a2`, the active-only roster selected
one active chart and excluded an inactive chart for the same provider. Both
provinces retained all expected form PDFs and embedded responses. We compared
every printed PDF by rendering each page at 135 dpi and matching the ordered
pages of each document, including multiplicities. All 189 Ontario pages and
221 BC pages matched the earlier single-patient run. Neither writer included
the inactive control. A separately selected two-member set included both.

For an imported synthetic chart in each province the legacy endpoint returned
409 with no ZIP. The current writer exported one chart with zero holds. Both
decrypted documents passed the schema. The comparison with the source found
130 exact fields, two expected sender and clock changes, zero missing fields and
19 additional fields. Ontario preserved report order. BC reversed the two reports.
All ordered fields in each complete report matched.

### Outside XML

The [3.0.6 draft](https://github.com/carlos-emr/carlos-forms-rourke/blob/b8d4937c56938764f54a9c71a11451ddc6d0201d/docs/2009-clinical-review.md)
declares every XML element required. The offline comparison at CARLOS
`19d67feca32` produced the same results on all eight synthetic records as
the previous run. No legacy document validated. One package document validated.
No pair matched field for field. Of 227 differences, copying 112 legacy results
would introduce a schema violation. The other 115 concern developmental
assessments, weight, exposure, nutrition and history. The review worksheet
identifies the questions that still need a clinician and the recipient.
The legacy route remains available.

### Browser downloads of individual forms

On the stock Ontario and BC schemas, Chromium listed all 61 installed packages.
We selected the approved synthetic 2009 edition and downloaded PDF, FHIR and XML
for one person and then the two-member set. Each PDF and FHIR download reported
one or two records and zero incomplete charts. For XML, the writer listed every
missing required name in declaration order. Both provinces returned these counts.

| Synthetic input | Elements written | Required elements absent | Screening slots absent |
| --- | ---: | ---: | ---: |
| Two distinct screening items | 410 | 62 | 3 |
| Ambiguous range | 407 | 65 | 5 |

The first case produced one incomplete chart. Together they produced two.
The range stayed in the omitted-answer list. For each record the present and
missing names exactly partitioned the 472 declarations. The new check reports
missing elements. It cannot certify a document for the recipient.

The earlier WAR was `2c2f1639b68caed3a691c6dcf64846e4fa9e9647b8519b032ea29397a4ea7fc9`.
The 3.0.6 check used the incremental test WAR
`25c07b166529798b27daea3940e9dc21152a565cf0f0c11fb903823250303de1`
with the updated XML compiler, writer, action, schema and translations.

### Missing XML elements and saved FHIR answers

The [standalone download](https://github.com/carlos-emr/carlos/pull/7676) offers two
independent options. Both start unchecked. The operator can include either file,
both, or just the review reports for an incomplete record.

![Unchecked options in a rendered selection page for a synthetic form](xml-download-options.png)

| Selection for incomplete records | XML under `incomplete/` | Saved answer file under `source/` |
| --- | --- | --- |
| Neither | No | No |
| Incomplete XML for review | Yes | No |
| Saved form as FHIR R4 | No | Yes |
| Both | Yes | Yes |

The FHIR file is the full authorized revision. It may contain identifiers and answers
outside the XML. Download it only when authorized to handle that information.
A refused record contributes neither file. The authorized reports contain field and
question identifiers without answer values.

[Desktop, both options selected](xml-download-desktop.png) · [Phone](xml-download-mobile.png)

The review reports agreed across Ontario and BC. We compared each missing destination
and its source identifiers with the installed 3.0.6 package. All 62 and 65 links
matched. Five destinations share one screening question. A missing destination
does not establish that the information is absent elsewhere in the system.

| Reason | Two items | Recorded range |
| --- | ---: | ---: |
| No recorded answer on the saved form | 53 | 53 |
| No mapped option selected | 5 | 5 |
| Requested demographic detail unavailable | 1 | 2 |
| Numbered slots left over after writing the list | 3 | 0 |
| Numbered slots where the range cannot be converted safely | 0 | 5 |
| **Missing required elements** | **62** | **65** |
| Present using the declared unassessed code | 35 | 35 |

The screenshots show sections of the actual plain text files in Chromium.
The first record has two screening numbers and the second has a free-text range.

![The question supplies two of the five requested slots](xml-review-short.png)

![The recorded range cannot be expanded safely into five selections](xml-review-range.png)

On each province, Chromium exercised all four combinations with one invented
record and then a two-person set. Each companion response matched the standalone
FHIR response, including the exact screening text. Standalone PDF and FHIR also
returned one and two documents as requested. The 24 downloads used the
incremental JDK 25 test WAR for CARLOS `065eb43d561`, SHA-256
`766b704ec52a3b5a1d5fd0a554d4d46c0e73ce48e812a6b94058aa4efc99edee`.
The installed catalogue contained 61 test-approved packages.

The final browser change in `fe36b4c7da0` clears both choices after submission.
Chromium checked the rendered JSP separately with empty and populated catalogues.
Two consecutive downloads against a test endpoint included both options on the
first POST and neither on the second. The server-side implementation passed
606 focused tests on JDK 25 with no skips.

The 2011 XML schema still requires five integers. Keeping the saved text in FHIR
does not make incomplete XML acceptable for import. The existing legacy export and
the clinic release requirements remain in place.

### Chart archives with the 3.0.6 package

| Stock schema | Forms printed | Summaries with embedded FHIR | Distinct PDFs | Printed pages | Summary pages |
| --- | ---: | ---: | ---: | ---: | ---: |
| Ontario | 51 | 51 | 102 | 190 | 150 |
| BC | 58 | 58 | 116 | 222 | 223 |

Each available record printed. Each FHIR response matched the installed title,
edition, release and manifest digest. There were no duplicate or unreferenced
files. Each old archive contained two reports. Each new one included both of
those reports plus the PDFs. The non-form comparison repeated the same 121
equal, 52 changed, 49 legacy-only and 142 current-only field classifications.

This time the 2009 record contained a screening answer without a box on Guide IV.
The package printed four guides and put the answer on its continuation page.
We checked the answer on page five in both archives. The two versions have
byte-identical report definitions, sheet selections, storage definitions and
paper assets. No growth chart was selected. All other documents matched the
control page for page at 135 dpi, including the 2017 and 2020 editions.

### Mixed permissions and revocation

Each provincial set contained three readable charts, one without chart access
and one archived membership. The browser and CLI excluded the archived member.
The chart denial held one patient. The CLI returned 5 for a package with held
patients. Both exports had identical membership, report types, version counts,
PDF page counts, FHIR answers and form refusals. The legacy control for the three
readable patients included no form attachments.

| Province | Data summaries | FHIR responses | Latest prints | Summaries only, NOT_AUTHORIZED |
| --- | ---: | ---: | ---: | ---: |
| Ontario | 8 | 5 | 4 | 3 |
| BC | 10 | 6 | 5 | 4 |

This exercise covered the 2-minute walk, invoice, mental health and BC workers'
compensation packages. Permission checks included form read access, author
restrictions, a patient-specific exclusion and the additional BC billing right.
An older revision retained its own FHIR response. Only the latest printed.
A denied form retained its summary without a print or FHIR response.
Revoking the two bulk permissions during the session then denied status,
download and standalone forms with HTTP 403. CLI status returned 3. The
separately authorized legacy screen still opened without a CDS link.

### First browser download

In a new disposable environment in each province we started with no export
configuration, store or keys. The paired CLI identified the missing setup.
The installer helper created the paths, two keys and time-zone settings under
the provisioning lock. Rechecking and repairing with the CLI preserved the
properties file and both keys byte for byte. We tested the helper and the
installed CLI package together with the WAR. A full operating-system package
install and an interactive browser were separate checks.

An administrator enabled delivery from the initially disabled settings page.
In both provinces the [chart Export button](chart-prefill.png) opened the form with the
patient already selected. The protected ZIP was the default. The worker
processed one chart with zero holds, the browser downloaded the package,
and a separate authorized request returned the ZIP password with no-store.
An independent reader decrypted and read every inner entry.

## Delivery choices in the saved job

On fresh Ontario and BC test databases we opened a synthetic chart in Chromium
over TLS. A clinic administrator enabled password, certificate and explicitly
acknowledged unprotected delivery. The password ZIP remained the default.
Each delivery used a separate submission key. All six jobs processed one
patient with zero holds.

| Published package | Download enabled | Password retrieval offered |
| --- | --- | --- |
| Password ZIP | Yes | Yes |
| Recipient certificate | Yes | No |
| Unprotected ZIP after acknowledgement | Yes | No |

We downloaded the password ZIP, requested its password separately and read
every entry with an independent ZIP reader. The response used `Cache-Control: no-store`. For the other two jobs we checked that the status withheld password
availability, the form was hidden, the button was disabled and no previous job
number remained on that form. This check covers availability for those two
modes. The [earlier installed run](#installed-browser-and-cli) checks the
certificate package contents.

### Download controls

The Ontario screenshots use the updated JSP and application classes from
[CARLOS #7676](https://github.com/carlos-emr/carlos/pull/7676) in a test WAR
with SHA-256 `e44763fd9ef434b0490de0f582e1e0798e58e8f19d04f94bf5f5a5b486246db0`.
Chromium checked that the actions were separated at both 375 and 1280 pixels,
that the status panel did not overflow and that the password button referred
to the instructions for sharing it safely. The screenshots contain no password,
patient details or job identifier.

![Download and password actions at desktop width](delivery-desktop.png)

[Phone width](delivery-phone.png) · [Recipient certificate](delivery-certificate.png) · [Acknowledged unprotected ZIP](delivery-plain.png)

## Rights in this evidence

The original text, comparisons, figures, synthetic examples and new form export
and settings screens use [AGPL-3.0-or-later](LICENSES/AGPL-3.0-or-later.txt).
The existing chart interface and its adaptations retain
[GPL-3.0-or-later](LICENSES/GPL-3.0-or-later.txt). Where a chart screenshot also
shows new delivery or roster text, its entry in [REUSE.toml](REUSE.toml) records
both grants. Each grant applies to its respective portion.

These notices cover CARLOS contributions. Any rights in third-party marks, fonts,
clinical instruments and external specifications remain with their owners.

## XML downloads and chart selection

Chromium opened the JSPs from CARLOS #7676 with fictional data and simulated
status responses. These screenshots show the selection step before any submission.
The browser tests checked single patients, named sets, invalid selections and
the absence of an automatic submission.

- [FHIR R4 XML for all saved versions](export-forms-fhir-xml.png)
- [Package XML and the optional review files](export-forms-package-xml-mobile.png)
- [Chart export when no package is available](export-forms-empty-mobile.png)
- [Review Reports and required demographics](export-forms-reports.png)

### Installed administration menu

[The Data Management menu](installed-export-menu.png) comes from a real
Chromium session against the packaged application with a synthetic Ontario
database. Both administration menus offered one link each for CDS and forms.
Both pages loaded successfully. The two removed action URLs returned HTTP 404.

### Installed form downloads

On an Ontario installation with 61 synthetic test approvals, Chromium downloaded
14 ZIP files for a single synthetic patient and a two-patient set. These included
FHIR R4 XML, FHIR R4 JSON, PDF and all four combinations of the two options
for package-defined XML. Both XML copies with missing fields were available
in the review directory only when requested. The browser checked the missing
field lists and confirmed that a saved FHIR JSON response can be included even
when the recipient XML is withheld. The form used the draft 2009 package.

- [Standalone XML on desktop](installed-fhir-xml.png)
- [Independent XML options on mobile](installed-xml-options.png)
