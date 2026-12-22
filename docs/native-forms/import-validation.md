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

## What the importer does

Use schema map `o19map-13` (format 8) with [carlos-ctl 1.5.5](https://github.com/carlos-emr/carlos-ctl/tree/33df9914aad9ed783987454cd8776abfda1d7766). The CARLOS package supplies both province mappings. The CLI runs the [history checks](https://github.com/carlos-emr/carlos-ctl/blob/33df9914aad9ed783987454cd8776abfda1d7766/carlos_ctl/o19forms.py) in the usual `import-o19` workflow. No form activation command is required.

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
