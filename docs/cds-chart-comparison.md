<!-- Copyright (c) 2026 CARLOS Contributors. -->
<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Comparing the legacy and current CDS chart exports

For [issue #7672, step 9](https://github.com/carlos-emr/carlos/issues/7672), both
writers exported the same synthetic patient in each province. Each of the four
archives contained all 15 common sections. **Clinical decisions remain** about the
allergy classification, archived medication status and other mappings below.
The current WAR contains only the new exporter. Reproduction uses a separate
historical WAR. These results do not establish clinical equivalence.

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

The counts below describe the native fixture and one inline HRM text report.
The [additional checks](#additional-checks) use separate fixtures. The initial WAR
predates the follow-up delivery digest, password response and settings redirect
changes. BC needed a restart
after the disposable runtime inherited Ontario's Flyway location. The runner now
checks both the billing region and migration location before starting Tomcat.

The [operator checklist](cds-export-operator-guide.md#check-export-access-before-upgrading)
covers the current button and permission behaviour. Clinics requiring 2009 XML
must check the [separate comparison and package release](https://github.com/carlos-emr/carlos-forms-rourke/pull/3)
before upgrading.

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

## Additional checks

### Installed forms and binary reports

The [downloaded archive comparison](https://github.com/carlos-emr/carlos/blob/efe91c623aed9fac27b4825d4e3545fec6852cba/README.md#downloaded-archives-at-1c9f3a94524)
used all 61 approved test packages and the stock provincial schemas. The legacy
archives contained two reports and no form PDFs. The CDS archives contained those
two reports plus a summary and a printed PDF for each populated form. Ontario had
51 available tables and BC had 58. Each summary contained one FHIR response.
Every response matched the package name, edition, release and manifest digest.
No PDFs were missing, repeated or unreferenced. An absent table cannot supply a
record. On additional disposable schemas with the remaining tables, all 61
printed in both provinces.

The binary HRM variant used the three-page synthetic Unicode PDF. The old writer
embedded it as base64. The new package referenced a separate file. The decoded
21,434 bytes matched in both provinces. Removing the form PDFs from the comparison
left the same classification of field differences as in the table above.

The [repeat with the 3.0.6 package](https://github.com/carlos-emr/carlos/blob/efe91c623aed9fac27b4825d4e3545fec6852cba/README.md#chart-archives-with-the-306-package)
also checked a screening answer that needed a continuation page. On the mixed
permission sets, the web and CLI exports agreed. Three Ontario and four BC
form records retained their summaries alone because of form access restrictions.
A separate denial of chart access held one patient in each province.

### Saved sets, problems and screening

The saved-set runs in both provinces selected the same two active members and
excluded the archived member of the set. Both old downloads were complete.
Both current jobs processed two charts with zero holds. Each chart received
only its own reports. The first chart retained the field comparisons above.
The second had 12 occurrences on each side. Its 98 legacy and 154 current
fields split into 51 equal, 33 changed, 14 legacy-only and 70 current-only.

- Both writers include active and resolved registry entries and exclude the
  deleted entry. They also keep the current and completed episodes. The old
  writer includes the deleted episode, giving five problem rows to the new
  writer's four. The current export carries explicit status, preserves a
  year-only date, removes ICD-9 punctuation and includes episode description,
  notes and source details. Coding systems, catalogue definitions and resolution
  dates agree. Review the treatment of deleted episodes before cutover.
- For the refused screening both agree on procedure day, type, refusal,
  result and reason in Past Health. The legacy writer generates a summary.
  The current writer carries the recorded comment and source extensions.
- Outside these added cases the comparison of the two charts, including
  the text and binary hospital reports, was unchanged.

### Imported structured records

The Ontario and BC tests imported the complete 16-category synthetic source and then
requested that chart through both channels. The old action refused with HTTP 409,
`Cache-Control: no-store` and no ZIP. It cannot represent the retained structured
record. We compared the decrypted CDS package directly to the original XML.

Each job reached READY with one processed chart and zero holds. The original
and returned XML documents passed the schema. Each export retained all 27 history
fields and all nine report fields exactly. The two reports can change places
because they follow the ordering of the import unit keys. The comparison checks
both complete reports, including occurrence counts and the order of their fields,
before aligning them. Of 132 input fields, 130 matched verbatim. The sender assigned
its own patient identity and expressed the same local appointment time with its
date-specific offset. No field was missing. Six additional fields carry personal
history context, three carry allergy context and ten supply two additional
`NewCategory` occurrences.

The fix checks that each imported editor row still agrees with its original
field, patient, note, sealed preparation and receipt. A changed value, missing
row, duplicate mapping, invalid seal or different owner still requires review.
The separate synthetic Ontario run covering combinations of history sections
and other chart categories went from 17 holds to 23 of 23 valid downloads.

### Selection and permissions

The two Administration menus now offer CDS chart and installed-form export.
Both links check the same operator rights as their destinations inside the existing
Data Management read gate. The following comparison predates removal.
Rendering both menus in Ontario and BC with eight combinations of privileges each
confirmed that existing access to backups or the legacy export does not grant
bulk CDS export rights. Test any custom roles using the
[operator checklist](cds-export-operator-guide.md#check-export-access-before-upgrading).

The old provider picker selects active patients. Use the active-only roster to
apply that same filter at selection. The existing all-status roster can also
select inactive patients. Both modes preserve the existing Merge Records rules.

### Linked charts and saved-set names

An additional comparison in Ontario and BC used five synthetic charts under one
provider in each province. Both runs gave the same results with WAR SHA-256
`e44763fd9ef434b0490de0f582e1e0798e58e8f19d04f94bf5f5a5b486246db0`.
One active chart had an inactive linked member. The other three charts were
inactive and unrelated. Each chart had a distinct allergy. We requested
demographics and allergies from each writer and included `NewCategory` for
CDS. We used a new submission key for each job and checked each allergy against
the owning chart after decryption.

| Selection | Legacy files and allergy entries | CDS files and allergy entries |
| --- | --- | --- |
| Active head or active-only roster | One file, both entries | One file, both entries |
| Inactive linked member alone | One file, linked member's entry | One file under the head, both entries |
| Set containing both linked charts | Two files, three entries in total | One file under the head, both entries once |

The repeated entry in the two legacy files belongs to the linked member.
CDS groups the selected charts before writing one file per head. It checks
each member separately. If one fails the access check, it holds the group
and can still deliver an unrelated authorized chart.

For the three unrelated charts we created three separate sets whose names
differed only in case or accents. Although the database treated the names as
equal, CDS selected exactly the intended single chart for each name. Check
the spelling of saved sets when comparing the writers. A set containing only
archived membership produced no ZIP from either writer. The old route returned
HTTP 500. CDS rejected the selection with HTTP 400, and looking up the submission
key confirmed that no job had been created.

## Reproduce

Use an isolated checkout of the last dual-writer revision to reproduce the old
tests. The normal Maven suite targets the current application. The separate runner
compares all archived test sources with the checkout, compiles a clean reference
and requires all 326 tests including the original XMLBeans checks to pass without
skips. It needs the same JDK and Maven settings as the application build.

```sh
git worktree add --detach ../cds-reference fe36b4c7da064b42d8d87e743bed4e2a402cdd1a
python3 scripts/ci/test-retired-cds-exports.py --reference ../cds-reference
```

The Spring pages of the retired export have a runner of their own, at the last revision that had them.
Most cases are the same; this one also checks chart isolation and failed report writes:

```sh
git worktree add --detach ../cds-spring-reference a1ba233e9c28d6f34220ebc5121e7d8f2dd0efd0
python3 scripts/ci/test-retired-spring-cds-exports.py --reference ../cds-spring-reference
```

For chart comparisons use a trusted pre-removal WAR with an independently recorded
SHA-256, a current WAR and an installed test image built from
`scripts/ci/cds-export-installed-runtime.Dockerfile` with the companion
carlos-ctl checkout under `cli/` in the build context. Use synthetic data only.
Never deploy the reference to a clinic. The host needs Docker, Python 3.11 or later,
lxml, Playwright and Chromium. The runner uses the locally available Chromium
executable or Playwright's installed browser.

```sh
compare_charts() {
    python3 scripts/ci/compare-cds-chart-exports.py --war "$WAR" --runtime-image "$IMAGE" \
        --reference-war "$REFERENCE_WAR" --reference-sha256 "$REFERENCE_SHA256" "$@"
}
compare_charts
compare_charts --imported
compare_charts --active-roster
```

The runner works through Ontario then BC, creating a fresh private network,
database and runtime for each writer in each province. Use `--province on` or `--province bc` to
run just one. The imported case checks the established refusal to generate a
partial legacy file and compares the current export directly to the source.
The roster case requires a CLI with `--active-physicians` support. It adds an
inactive chart under the same provider and requires exactly one exported patient.
The temporary database password and JDBC properties travel through standard input.
The containers keep them in private files on memory-backed mounts.
Only Tomcat's loopback TLS port is published. The cleartext legacy archive is
enabled solely inside that disposable test runtime. The comparison checks the
ordered field paths and equality classifications against these findings, checks
the independent native fixture facts and compares the original report bytes,
HRM text and HRM times. A difference in the expected path classifications requires review. The script
prints counts and fixed diagnostics, omitting chart contents, identifiers,
filenames, passwords and server error text.
