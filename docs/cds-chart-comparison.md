<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->

# Comparing the legacy and current CDS chart exports

For [issue #7672, step 9](https://github.com/carlos-emr/carlos/issues/7672), both
writers exported the same synthetic patient in each province. Each of the four
archives contained all 15 common sections. **Clinical decisions remain** about the
allergy classification, archived medication status and other mappings below.
This comparison supplies evidence for retirement. It does not approve removal of
the legacy action or its libraries.

## What ran

The comparison used an incrementally compiled WAR at `570905a8491` (SHA-256
`883d13cff12a86e49a6a864e731544c6a668c4ce6a3b1dcec7402bbea7a2b2e2`),
Ubuntu 26.04, Java 25, Tomcat 11, carlos-ctl 1.6.1 and MariaDB 11.8.10.
The complete Flyway chains created 532 Ontario tables (156 migrations) and 523 BC
tables (143 migrations). Neither database needed a schema adjustment. The same
fictional patient address in Ontario was used with both billing regions.

The legacy download came from a signed-in browser over TLS, with the single-patient
Struts form, a real CSRF token, EMR DM 5.0 and every category selected. The current
writer used the installed CLI with the OMD 5.2 profile, those categories and
`NewCategory`. Each CLI job finished READY, with one processed chart and none
blocked. We downloaded each encrypted package through the CLI and decrypted it
with the corresponding synthetic recipient. The installed fixture's independent
history, care, laboratory, medication and native report checks passed in both
provinces. The second report is the existing fictitious Hospital Report Manager
(HRM) imaging fixture, addressed to this test patient and provider.

These two charts cover the native fixture and one inline HRM text report.
Imported charts, binary HRM attachments, installed forms, bulk selection and
the migration of menu links and rights were outside this particular comparison.
The WAR predates the follow-up delivery digest, password response and settings
redirect changes. Those changes have separate Java coverage. BC needed a restart
after the disposable runtime inherited Ontario's Flyway location. The runner now
checks both the billing region and migration location before starting Tomcat.

The [operator checklist](cds-export-operator-guide.md#check-chart-access-before-retiring-a-legacy-route)
covers the current button and permission behaviour. Keep the old routes available
while the independent [2009 XML comparison](https://github.com/carlos-emr/carlos-forms-rourke/pull/3)
and clinic release are outstanding.

## Field counts

The table applies separately to ON and BC. Rows count direct children of
`PatientRecord`. A field is a leaf element or attribute at a namespace-qualified
path, including the ordinal of each repeated sibling. Content is compared
exactly after XML parsing. A changed value means the path exists in both outputs.
Reordering, regrouping and different schema choices can move a value to another
path. The last two columns therefore do not measure lost or gained clinical facts.

| Section | Old rows | New rows | Same | Changed | Old only | New only |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Demographics | 1 | 1 | 18 | 2 | 0 | 0 |
| Personal history | 1 | 1 | 0 | 3 | 0 | 9 |
| Family history | 1 | 1 | 3 | 0 | 0 | 7 |
| Past health | 1 | 1 | 1 | 0 | 0 | 6 |
| Problem list | 1 | 1 | 1 | 0 | 0 | 6 |
| Risk factors | 1 | 1 | 1 | 3 | 0 | 3 |
| Alerts and special needs | 1 | 1 | 1 | 0 | 0 | 6 |
| Allergies and adverse reactions | 1 | 1 | 5 | 1 | 1 | 12 |
| Medications and treatments | 3 | 3 | 34 | 29 | 23 | 10 |
| Immunizations | 1 | 1 | 0 | 4 | 3 | 2 |
| Laboratory results | 3 | 4 | 23 | 0 | 6 | 24 |
| Appointments | 1 | 1 | 8 | 0 | 0 | 1 |
| Clinical notes | 1 | 1 | 5 | 1 | 5 | 0 |
| Reports | 2 | 2 | 19 | 8 | 4 | 9 |
| Care elements | 1 | 3 | 2 | 1 | 7 | 7 |
| NewCategory | 0 | 8 | 0 | 0 | 0 | 40 |
| **Total** | **20** | **31** | **121** | **52** | **49** | **142** |

Each legacy record had 222 fields and each current record had 315. All old
fields matched across provinces. Only two current values differed across
provinces, the prevention source's insertion timestamp and the generated
relative report filename. The report bytes matched exactly.

## Why the paths differ

- **Demographics.** The new vendor identifier adds the CARLOS sender prefix
  `C` to the local number. The phone keeps its punctuation. Its digits agree.
- **History, problems and alerts.** All six sections carry the source context
  and archival flag in two versioned residual elements, each with a name, type
  and content. Family history adds a visible archival notice. Its relationship,
  partial start date and description agree. Personal history preserves the
  narrative in two dedicated residual elements. Both personal history and risk
  factors replace the old free-text summary. The risk factor itself agrees.
- **Allergies.** The fixture deliberately has `TYPECODE=0` and `nonDrug=0`.
  The two readers disagree. The old one reads the former as non-drug (`ND`)
  and assumes allergy (`AL`) without a drug reference. The new one reads the
  latter as drug (`DR`) and leaves the unrecorded reaction type absent. It
  retains archive status, onset age, reaction onset and the source record in
  four residual elements. A clinician should confirm which field should govern
  inconsistent historical rows. The start and entry dates, agent, severity and
  reaction text agreed.
- **Medications.** The first and third rows trade places. Aligning the three
  source treatments explains the apparent changes in quantity, refill count,
  dosage, notes, instructions and start date. The old writer reports a brand for
  the archived custom treatment. The new writer uses the authored custom name.
  It preserves dosage text in the description and emits structured strength
  and a DIN only for the verified catalogue product. The other two regional
  identifiers and original strength text remain in the source details. The
  one-month course stays a calendar month instead of becoming 30 days. The
  chart's once-daily `OD` becomes CDS `QD` to avoid the right-eye meaning.
  The old writer exports the archived treatment as `Active`. The new one uses
  `Aborted` for its discontinuation reason, while the unknown status on the
  second treatment remains unknown. Review the archived treatment interpretation
  before cutover. Past-medication flags use the Y/N choice where known.
  The old local drug identifier, zero refill duration/quantity and fixed
  non-authoritative flag are absent from the corresponding new standard fields.
  Versioned medication source and archive elements replace the old regimen,
  strength and pharmacy-instruction residuals. The two source prescriptions
  are also carried separately, including one without remaining drug rows.
- **Immunizations.** With no product name the legacy writer uses the catalogue
  code `Inf` for both name and type. The new writer preserves the recorded
  `Flu` name without adding a type. It keeps the recorded time, uses Y/N for
  refusal and carries the prevention row instead of a generated summary.
- **Laboratories.** The old report includes only the first value of a repeated
  OBX result. The new report carries both values separately. The second panel
  has only a collection day, so the new writer keeps day precision. It also
  preserves accession, requisition timing where present, order and panel
  details and comments, represents the reference interval as text and uses
  coded abnormal flags, including unknown when empty.
- **Appointments.** Eight fields match, including reason and time. The added
  notes line preserves the booking name.
- **Clinical notes.** The new writer includes the original and edited note with
  revision details. The old text is contained in the new one. The same provider
  appears once for the two revisions and the new writer omits the assumed
  physician progress note type.
- **Native report.** The original embedded text exactly matches the new UTF-8 file
  byte for byte. The new writer uses binary file delivery with a relative
  path and a file extension. It maps the native consult type to Consultant
  Report and retains its subclass where the old writer used Other Letter. It
  preserves the source author as free text, uses the reviewer's stored spelling,
  keeps the event day and adds the received day. The old event field included
  time. The new report notes retain source context including the description
  and review timestamp.
- **HRM imaging report.** Both reports carry the complete 235-character source
  text. Sixteen fields match exactly, including the classification, status,
  observation and sender. The legacy event, receipt and observation timestamps
  have a redundant `.000` fractional part. Parsing both sets confirmed three
  identical instants. The new writer adds the recipient’s given and family names
  and the source context in Notes. These account for the three added fields.
- **Care.** Height and blood pressure move to separate occurrences. Seven fields
  move with them and the weight's decimal spelling changes with equal numeric
  value. The current package preserves all four source observations, including
  temperature, which lacks a dedicated care field in this example.
- **NewCategory and packaging.** Eight five-field entries carry four observation
  records, two prescriptions, one laboratory record and one appointment record.
  Each package includes a readme and a log. The new one uses a CSV event log
  and carries the report beside its patient XML. Archive naming, generated
  metadata, logs, ZIP compression and encryption are outside the XML field
  counts. Only the current transfer was recipient-encrypted in this test.

## Reproduce

Use a trusted packaged WAR and an installed test image built from
`scripts/ci/cds-export-installed-runtime.Dockerfile` with the companion
carlos-ctl checkout under `cli/` in the build context. The host needs Docker,
Python 3.11 or later, lxml, Playwright and Chromium. The runner uses the
locally available Chromium executable or Playwright's installed browser.

```sh
python3 scripts/ci/compare-cds-chart-exports.py --war "$WAR" --runtime-image "$IMAGE"
```

The runner works through Ontario then BC, creating a fresh private network,
database and runtime per province. Use `--province on` or `--province bc` to
run just one.
The temporary database password and JDBC properties travel through standard input.
The containers keep them in private files on memory-backed mounts.
Only Tomcat's loopback TLS port is published. The cleartext legacy archive is
enabled solely inside that disposable test runtime. The comparison checks the
ordered field paths and equality classifications against these findings, checks
the independent native fixture facts and compares the original report bytes,
HRM text and HRM times. A difference in the expected path classifications requires review. The script
prints counts and fixed diagnostics, omitting chart contents, identifiers,
filenames, passwords and server error text.
