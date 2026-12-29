# OSCAR 19 history in the configurable native forms host

**All nine imported revisions remained unchanged after ten CARLOS saves.** The trial used synthetic records from the original OSCAR Galaxy 19.5036 application. Each of the five tables matched the source, including the original patient, author, revision numbers, dates, flags and child keys. See the [comparison data and digests](evidence/oscar19-history.json), [screen comparison](visual-parity.md) and [FHIR contract](standards.md).

| Check | Rourke 2017 | BC-AR 2020 |
|---|---:|---:|
| Revisions saved through OSCAR | 2 | 7 |
| Child rows | 868 flags | 176 short answers and 2 long notes |
| Original cells compared after updates | 3,794 | 1,103 |
| New CARLOS revisions and receipts | 3 | 7 |
| Browser value comparisons including repeated reads | 15,050 | 20,371 |
| Original cells changed | 0 | 0 |
| Unexpected browser errors or mismatches | 0 | 0 |

## BC Rourke 2009 with schema map format 9

Use carlos-ctl 1.6.2 or later with the matching CARLOS database package. This number versions the **OSCAR database mapping**. The questionnaire ZIP remains at format 1. The form reader remains carlos-modular 1.0.0.

The BC schema upgrade checks the existing table before adding 288 signed nullable flags with their exact original names. It preserves the 1,227 existing columns. The resulting 1,515 columns cover both the 813-column BC source and the later edition. An unexpected destination is left unchanged. If a source field has no safe destination, keep the complete source and resolve the mismatch before importing. See the [database import guide](../o19-import-deb.md).

1. Keep all original revisions and the source schema. Run the matching import dry run. Reconcile keys, ownership and all columns, including blanks and SQL NULL. Never use an unreviewed positional INSERT across the two layouts.
2. For a verbatim history the importer copies only columns present in the source. The BC rule requires nullable destinations with no value supplied for missing fields. An old checkbox value of zero, an absent column and an unknown code have different meanings. No client primitive default may supply a historical answer. Verification compares text after lossless character conversion and checks absent columns for fabricated values.
3. Install Rourke 2009 release 3.0.2 with the reviewed inventory after importing the records. Reapply the inventory if the package preceded the transfer. Verify the high-water mark covers every original ID before editing. A source that has already allocated continuation IDs requires reconciliation before adding historical rows.
4. Reopen an earlier record through the chart. Check the earlier BC codes under retained values. Unconfirmed meanings use the column identifiers. A SQL NULL carries no assertion. Check the original and an unrelated note edit separately, including the authorized FHIR export. New revisions use the transactional continuation store. The original MyISAM or Aria history stays frozen.

The supplemental BC test used one synthetic 813-column record, including 72 occurrences each of NULL, 0, 1 and 7 among the 288 BC fields. The copy and reconciliation checks preserved the original values and left 702 absent fields NULL. The schema upgrade was also exercised twice on both MyISAM and Aria. These are selected tests. Complete the clinical and restore checks in [the worklist](engine-workflows.md#f52-integration-gate) before clinical cutover.

### Retest with the 2026 Stable release

Four synthetic records saved through the [Stable 19.5040 application](https://bitbucket.org/oscaremr/oscar/src/b425be066fa17f7dff0a4e0ee58e41bf89b83d81/) were copied by name. All 498 values matched. In CARLOS, Playwright opened each original, downloaded its QuestionnaireResponse, edited one answer, saved a new revision and reopened both IDs. Only ID, formEdited and the selected answer differed in the new rows. The originals and their exports remained unchanged.

| Table | Values compared | Edit |
|---|---:|---|
| form2MinWalk | 22 | Q1Cmt |
| formAlpha | 48 | comments |
| formBCBirthSumMo2008 | 218 | consultTo |
| formBCBirthSumMo | 210 | consultTo |

The separate 813-column Rourke test above also passed the browser sequence. Its note edit generated a continuation. Original flags stayed distinct, including unrecognized codes in the retained values of the FHIR response. The legacy Rourke 2009 XML export refuses histories it cannot represent before writing an archive. That includes a missing or zero visit date, an incomplete layout, missing choices and nonbinary values. The older XML format cannot express those differences.

These Stable and BC browser trials used isolated MariaDB databases and the mapping, copy and verification functions directly. The combined rehearsal below exercised the CLI separately.

## OSCAR Pro differences

Do not assume OSCAR 19 and OSCAR Pro have interchangeable backups. Check the actual source against its own schema. This comparison used the [public WELL snapshot of January 2025](https://bitbucket.org/oscaremr/oscarpro/src/b8950a3b4d7704002933d229eca58af7064e47bc/database/mysql/oscar.sql). A current hosted release may differ.

### Importing archived visits

Use the matching carlos-ctl 1.6.2 importer with schema map format 9. Retain the original dump. Stage the physical tables, including all five Rourke 2009 components. Check the dry run and review the source-only tables before acknowledging `unknown-as-archive`. Importing a form definition never moves patient data.

* **Chart visibility.** For a supported chart form with `archived`, the importer keeps the full original table in `o19_archive`. Only explicit zero enters the active chart. A one remains archived. A missing value or an unrecognized code in the status column stops the transfer. This rule applies to both OSCAR 19 and Pro. An OSCAR 19 layout without a status column keeps its normal transfer path.
* **Growth charts.** For `formGrowth0_36` with `chart_type`, only active WHO visits enter the live WHO chart. The archive retains CDC plots with the original growth standard. Unknown chart types require reconciliation.
* **Rourke 2009.** The importer joins the base and up to four page rows per visit by ID without using the Pro view. Missing pages leave NULLs. Orphan pages, conflicting visits and incompatible profiles stop the transfer. The original five tables remain in the archive.
* **Rourke 2017 and 2020.** The 162-column Pro 2020 profile maps to the 348-column CARLOS table. Absent fields stay NULL. A shared flag needs the exact edition and visit ID of an active parent. The importer keeps other flags in `o19_archive.form_boolean_value` and `import_archived_form_boolean_value`. A matching number in a different edition has no effect.
* **Recovery.** Verify the active and archived copies before cutover. Keep the original dump and back up `o19_archive` separately. The regular CARLOS database backup omits that schema. The archive contains clinical data and requires the same access controls. Keep active flags with the live database when restoring the complete record. The importer reserves historical identifiers before new chart visits are added.

### Tested scope

The mixed test used physical definitions from the public Pro schema, a CARLOS Ontario destination and synthetic visits. Across 42 form parent tables plus the split Rourke 2009 layout, all 87 visits were preserved. The active chart received 43. The archive retained 43 archived visits and one active CDC plot outside the WHO chart, along with the original active records. Export checks matched all 95 original rows across 47 tables including the eight page rows. Six active and six archived checkbox answers reconciled across editions, including NULLs and a nonbinary code. Copy retries and pre-cleanup comparisons ran against the preserved source. The normal staging client restored 48 physical definitions and 107 synthetic rows with both 16 KiB and 32 KiB MariaDB pages. The importer recognizes one specific row-capacity warning on creation of six empty Pro form tables. A data-write warning still fails the restore. The mixed form test passed 148 verification checks and 60 checks before cleanup. These are form-level tests. Rehearse the site's complete transfer separately.

In a separate browser trial of records already placed in CARLOS, three synthetic Pro Rourke 2020 visits opened. The archived visit had no write token. Two active visits accepted separate revisions with all nine flags intact, including a NULL and a 7. Ten conflicting 2017 flags sharing the original IDs never replaced those answers. The original SQL rows and QuestionnaireResponses were unchanged.

Already converted databases require a separate visibility review. The native mapped and continuation stores protect marked originals from edits. An original already in a live table can still be selected for reading. The import archive is a database for preservation and reconciliation. [Issue #7590](https://github.com/carlos-emr/carlos/issues/7590) tracks in-app archive access and the wider review of the 42 tables. [Issue #7591](https://github.com/carlos-emr/carlos/issues/7591) tracks independent validation for OSCAR 15 and OSCAR 12.

### Complete synthetic clinic rehearsal

The [CLI used for this rehearsal](https://github.com/carlos-emr/carlos-ctl/commit/2bec33bebc5b45b800178f9af24d2b92673912d5) completed `import-o19` with exit code zero, including final verification. This trial ran the command in development mode with a local state and document directory. It used a pristine Ontario target, schema map `o19map-14+6931ec59`, the [OSCAR 19 demo fixture](../../scripts/migration/o19/build-o19-fixture.sh) based on `a7900d569d3faf741993e5e1da8c14021bbefede` and 48 Pro form tables with synthetic visits assigned to demo patients. The combined fixture differs from the separate 2026 Stable browser trial.

* The dry run identified the expected fixture exceptions, including one absent attachment. The source had no pre-export digest file. An independent format 4 digest comparison verified all 34,609 rows in all 525 source and staging tables, with no unreadable rows. Include source digests with clinic transfers.
* All 525 tables were processed. P4 reported zero mismatches. Final verification reported 1,227 checks passed, six comparisons intentionally omitted for transformed non-native tables and zero accepted mismatches. The document step produced one PDF notice for the missing source attachment. Review the clinic-specific findings before cutover.
* A separate MariaDB dump and restore of 48 original archive tables and 52 associated application tables preserved every compared row. Verification against the restored pair found the same 43 active and 43 archived visits, CDC plot and 12 flags.

This trial left staging intact. It used a disposable database with no deployment backup, phone conversion or service restart. Rehearse full backup, restore, clinical access, application startup and the source site's actual schema before live use.

## Earlier format 8 verification

This earlier trial used schema map `o19map-13` (format 8) with [carlos-ctl 1.5.5](https://github.com/carlos-emr/carlos-ctl/tree/33df9914aad9ed783987454cd8776abfda1d7766). The CARLOS package supplies both province mappings. The CLI runs the [history checks](https://github.com/carlos-emr/carlos-ctl/blob/33df9914aad9ed783987454cd8776abfda1d7766/carlos_ctl/o19forms.py) in the usual `import-o19` workflow. No form activation command is required.

* The pinned upstream schema predates the [five Galaxy tables](../../scripts/migration/o19/fixtures/galaxy-native-tables.sql). The [optional Invoice profile](../../scripts/migration/o19/fixtures/legacy-invoice.sql) follows the historical JSP declaration and the supplemental OSCAR trial. Both provinces now have a clinical destination for all six tables. Flyway creates missing tables and leaves existing definitions and records intact. Check custom schemas before proceeding.
* P2 checks the staged inventory and profile. A family may be completely absent. When present, Rourke 2017 requires its 161-column parent and the shared flag table. BC-AR 2020 requires its header and both child tables. Personal Invoice requires all 21 columns. Unknown-table acknowledgement cannot bypass these rules.
* P4 normalizes staged table spelling and checks column coverage, types, nullability, character sets, key collations, unique keys, positive revision numbers, patient ownership, exact flag discriminator, page range and child links before copying. Source flags for other editions require a separate parent mapping. Never join those rows by numeric ID alone. A populated BC Rourke 2009 source with unmapped columns is blocked even if all answers are blank. Retain the complete source for a compatible clinical profile.
* Each of the six copies is an unfiltered statement. A retry after a lost completion checkpoint may recognize a committed copy only when the ledger records its start and all keys, counts and values match. A conflicting or partial table stops the transfer. Retain the stage and target for reconciliation. The retry never deletes a clinical table's contents.
* The copy preserves original identifiers and every column, including SQL NULL, zero dates and literal blanks. Automatic text repair is refused for these tables. P4 and P7 compare row totals and every source field independently of the copy expression. Text comparisons use UTF-8 and binary equality, including key spelling and trailing spaces. Missing rows, different patients, unlinked answers or changed values remain blocking findings even with a content acknowledgement. Checks report counts and table names without chart values.
* The CARLOS host uses its normal permissions, session, clinical routes, approved form directory and catalogue. The tested unpinned legacy rows opened directly. A successful edit appends a new revision and receipt. The original records stay in their native tables. Retain the reviewed package for every recorded digest. A later edition or site-specific layout needs its own evidence before any historical binding.

## Format 8 transfer check

A fresh MariaDB 11.8.10 installation applied 125 Ontario or 121 BC migrations.
A second startup applied none. Separately, replaying the two new migrations
against four existing tables with incompatible test definitions preserved
all definitions and twelve fixture rows. An unchanged custom table still
requires compatibility checks. The [migration regression](../../scripts/test-native-form-history-migrations.py)
checks all six partial BC-AR table combinations. Missing tables can be created
beside empty ones. Any row, including one with a null answer, blocks creation
until the missing history is reconciled. Views and conflicting case-sensitive
names also block creation. Preserve the original backup and review any
conflicting objects before attempting a repair.

Two Ubuntu 26.04 builds of the same CLI commit produced the same
[package bytes](../testing/release-2026.08-lifecycle-baselines.json).
Using the packaged importer, each fresh provincial target received the nine
original synthetic OSCAR revisions above plus one saved [supplemental
Invoice](release-2026.08.md#supplemental-historical-installations). Across all
six tables, 4,918 cells matched the independent export on each target. The
form-level run used original patient keys, the generated province mappings,
P4 copy and checkpoint functions, and count and value verification. The
[database tests](https://github.com/carlos-emr/carlos-ctl/blob/33df9914aad9ed783987454cd8776abfda1d7766/tests/test_o19_native_forms_mariadb.py)
also covered interrupted completion, partial tables, conflicting edits,
missing destination columns and wrong links. Earlier archives require
the separate recovery procedure below.

For five BC tables the 5040 storage profiles identified 557 possible text
narrowings. Each source type was exercised against its actual CARLOS target
width using the CLI's generated SQL. All 557 ASCII values at the limit fit
and the 557 values one character longer were flagged. A real overlength
value still requires reviewed storage capacity before transfer. These
tests do not establish that any individual clinic's data fit.

## How the earlier format 7 browser trial ran

1. Start with an isolated OSCAR Galaxy 19.5036 installation, its Ontario schema with the Galaxy patch, and one synthetic chart. In Chromium, enter values on the native forms and use the normal Save action. The test supplied dates directly to the existing calendar inputs and dispatched change events. OSCAR's missing autosave script and BC page script error were present. All nine manual submissions succeeded. The test did not create the source form rows through SQL.
2. Export original rows in UTC. Record every column, including SQL NULL, under its original name. Order by native keys and compare the exported values against the live source with null-safe binary comparisons. Restore the same demographic key in isolation. Compare staging to that independent export.
3. Test the live CARLOS Java 25 application on Ubuntu 26.04 with MariaDB 11.8.10. The live application used the generated copy classifications with the CLI's P4 copy functions. Separately repeat staging checks, the packaged format 7 P4 transfer, P7 row and value functions and independent comparison on empty destinations in the same database instances. Both passes yielded identical original values. The latter test used a demographic key projection and the relevant form tables. This is a form-level rehearsal, with no whole-clinic P0–P7 cutover.
4. For Rourke, open both original records, each of the four guides and All. Compare every control through manual save, timer autosave, subsequent manual save and latest chart reopening. Test changing feeding choices, a measurement, dates and supplementary notes. Verify all 17 original nulls, 250 blank strings and 868 flag rows, and the 35,897 unrelated Rourke 2020 flags in the separate live fixture. A stale second editor returned HTTP 409 with unchanged storage. A separate MariaDB transaction test forced a late note failure, verified rollback and checked four-page PDF output.
5. For BC-AR, read all seven original revisions on all six pages. Exercise each page's Save, navigation with unsaved answers, deliberate discard, stale editor, invalid date and shared versus local clearing. The 401-character Unicode note retained CRLF bytes through five unrelated saves. On deliberate editing, the browser normalized line breaks to LF in the new revision. The final clear retained the existing shared row as an explicit blank and removed the cleared local row from the new revision. Original header, answer and author timestamps remained exact.
6. Repeat the new-chart screenshot run. The 22 full-page and viewport PNGs matched the earlier candidate. The [visual report](visual-parity.md) separates the five BC-AR corrections from comparisons to the original CARLOS screens. The historic browser trial checked answer values, with no claim of pixel equivalence to OSCAR.

In additional disposable database tests, introduce missing children, orphaned references, an incorrect flag discriminator, an invalid page, changed text and NULL-to-blank substitutions. Force an explicit failure for each loss. Retain valid zero dates and nullable, unusual or false flags exactly. Verify the CLI's optional [MariaDB tests](https://github.com/carlos-emr/carlos-ctl/blob/5da93998a79f741752f9b6c120d86c25c6bbf439/tests/test_o19_native_forms_mariadb.py) with a disposable test server. The browser fixture had no null BC header creation date. Repository and database tests cover that case separately.

## Earlier format 7 build and regression evidence

The Java 25 application passed 433 focused tests and four additional
MariaDB storage and PDF tests with no skips. The CLI test run against
the application checkout passed 2,358 tests and skipped 181 tests with
optional prerequisites. The CARLOS migration suite passed 368 tests and
skipped 22. Four dedicated CLI database tests passed separately on
MariaDB 11.8.10. These counts describe separate runs and overlap.

Three clean Ubuntu 26.04 builds of the CLI produced identical Debian
packages. The installed CLI library
generated a byte-identical standalone assessment script. The packaged
modules repeated the checks against both imported datasets. An additional
BC transfer used the packaged CLI with both form families together.
All 4,897 cells in the five tables matched the original OSCAR export.
The [installed-package CI job](https://github.com/carlos-emr/carlos-ctl/blob/5da93998a79f741752f9b6c120d86c25c6bbf439/.github/workflows/ci.yml)
also runs the four dedicated database tests. The separate
CLI-only container correctly refused the application-dependent preflight
command without a CARLOS Debian installation. The application itself ran
from the Java 25 WAR in the two browser trials.

## Recovery and release checks

1. Before import, inventory live and archived tables, installed province, schema, patient links, field names, attachments and editions. Retain the source backup and an independently tested restore. Run the matching [import assessment](../o19-import-deb.md) before allowing any cutover.
2. For an in-progress run that copied rows with an older mapping, keep the source and diagnostics. Restore the matching pre-import database, document tree and state snapshot before starting again. An upgrade cannot safely reinterpret a partial transfer.
3. If a past import archived these tables, preserve the archive and the current live database. On isolated copies compare original keys, patients, complete versions and links against any CARLOS edits. Reconcile conflicting or missing keys under clinical review. Do not import over a live database or discard the only archive. This change does not automatically backfill archived records.
4. Before clinical deployment, rehearse a full backup through P0–P7 and restore for the site's actual province and versions. Verify chart access, reports, authorization, language, historical packages, restart and rollback. Check site-specific schemas and unrecognized flag owners independently. These results qualify the two tested workflows for review. Keep existing routes available until the site-specific and clinical checks pass.
