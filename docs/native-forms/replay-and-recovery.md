# Reopening imported native records and checking recovery

The release team should verify two ways of reopening a record after an edit. Open the receipt's exact ID, then follow the chart's **latest** shortcut. The two paths can disagree even after a successful SQL commit. Keep the original revision available during both checks.

## What the repeated installation proved

These trials used synthetic records only. The application was built from `e7a038cf1591ccaf9428639552a29d16d113c79c` with WAR SHA-256 `0568aa0e507fb23a2503990205f2bdd2372e62f5436aaf389d95917e7adea6f5`. The [qualification catalogue](qualification-catalog.json) had SHA-256 `f6f30dddf9f980c1c925961a63f3d892fcf61ece3ef9a9df5e0269a04a59cf88`. The time check described below was added after this trial. Repeat it on the proposed release artifact.

| Installed application | Imported workflows | Original rows | Cells preserved | Browser saves | Configured latest links checked |
| --- | ---: | ---: | ---: | ---: | ---: |
| Ontario | 36 | 38 | 4,829 | 37 | 32 |
| British Columbia | 11 | 20 | 11,396 | 17 | 11 |
| Total | 47 | 58 | 16,225 | 54 | 43 |

- Of the 58 source records, 49 came from OSCAR 19.5036 native saves, including a Personal Invoice transferred under supervision. Six supplemental rows covered broken OSCAR writes. Three more initialized a historical BC upgrade. The [source trials](release-trials.md) and [supplemental imports](release-2026.08.md#supplemental-historical-installations) describe those exceptions.
- P4 and P7 exercised 57 rows from 46 workflows in isolated table copies. The Invoice used its optional legacy schema and a separate supervised copy. Exact comparisons preserved 4,424 SQL nulls and 6,356 empty strings. The ten additional lab fields and the additional BPMH field remained null. The 27 unrelated Ontario rows were unchanged.
- Fifty-two saves appended linked revisions. WCB and BPMH retained their original read-only history and each created a new document. Compare WCB at clinic-local date and time precision and BPMH at clinic-day precision. The 52 timestamp values were within one whole second of their receipts. Compare selected answers and unchanged fields independently of receipt checks.
- SQL ordering and source IDs agreed for all 47 workflows on fresh installations with matching clocks. Each of the 43 registered shortcuts opened the expected ID in Chromium. Four direct forms had no shortcut registration. For CARLOS-only Rourke 2020, the create, edit and latest checks ran separately, covering 1,551 controls. OSCAR 19.5036 has no corresponding route.
- This WAR retained the legacy Rourke 2009 route and rejected the pilot configuration. The [separate Ontario trial](../../scripts/native-forms-pilot/README.md) used a different binary with SHA-256 `7df8a28403a2eb081420aec897fae3e179645cc3edf0d6a2e824cf16743969c7`. The pilot preserved 1,227 source cells and compared 14,604 displayed answers. The pilot's five comparisons must remain separate from the 107 views of the standard build.

## Repeating the checks with timestamp verification enabled

The application built from `5af193bdb52c95941c3dd696227641e73bf9c615` (WAR SHA-256 `77072f80682ee1e39cd8b36d81eefde279a6835367f9134eb29fcb7c1a053959`) used the same catalogue. Both profiles ran on fresh databases with XML enabled and the JVM and database session set to `America/Toronto`.

- Repeated the table above. The 58 historical rows, 54 saves, 43 registered links and separate Rourke 2020 creation, edit and latest link all passed. The 52 timestamped edits were within one second of their receipts at whole-second precision. A second Ontario chart retained all 551 controls and had no form or ledger rows before or after.
- Compared all 107 installed opening screens, viewports and control inventories with the previous build. All matched. Against original CARLOS, 98 full pages and 95 viewports were pixel-identical. The four additional viewport differences were seven pixels on each of BC-AR pages 2 and 3 and one pixel each on Chart Checklist and Personal Invoice. The BC-AR 2012 calendar correction fell below the viewport.
- For 35 imported workflows, compared the original controls with the original revision after saving and the edited controls with the new revision. All matched. Comparing source data with the browser required 16 date-format conversions, six equivalent numeric spellings and one normalization of line endings. Separate workflow checks covered the remaining 12.
- Shifted one synthetic Self Assessment edit by one second with a MariaDB `BEFORE INSERT` trigger. The browser received HTTP 503 with the edit-time warning. The revision list, 93 controls, receipts and all 37 Ontario archive files stayed unchanged. The test removed the trigger and confirmed it was absent.
- Opened billing from a separate WCB report. The patient, report ID, two fee codes, diagnosis and date matched. The selector offered the single eligible test physician and left the default blank. The report reopened read-only. Billing and billingmaster stayed empty. All 20,760 previously checked values in 15 tables were unchanged.

## Align the application and database clocks

The shortcut orders ordinary clinical forms by `formEdited DESC, ID DESC`. XML recovery uses a local, second-precision edit time in the filename. A test server with a Toronto JVM and a UTC database session stored Toronto wall time as UTC on archive-enabled writes. The application saved the correct answers under new IDs. An independent sort still put an older revision first for 30 Ontario and nine BC workflows. The actual BC shortcut opened that older revision in all nine cases.

1. Check the clinic's named `CARLOS_TZ`, the running JVM's default zone, JDBC connection settings and the actual pooled MariaDB session. For a database managed by `carlos-ctl`, review `db-apply-settings` during the planned maintenance window. It can load time-zone data and restart MariaDB. On an externally managed database, coordinate the equivalent settings with its operator. Renew pooled connections after configuration changes.
2. Compare `SELECT @@global.time_zone, @@session.time_zone, @@system_time_zone, CURRENT_TIMESTAMP, UTC_TIMESTAMP(), UNIX_TIMESTAMP()` in a fresh session with the application. The server's operating-system zone alone cannot show the session setting. Exercise winter and summer through the application driver. For both dates, bind a whole-second JDBC timestamp twice to `SELECT UNIX_TIMESTAMP(?), CAST(? AS CHAR(19))`. Confirm both its epoch and its clinic-local wall time. Keep the importer's explicit UTC session for physical comparisons.
3. Open and edit an imported synthetic record. Check the original, the new record, the receipt and the actual shortcut. Repeat after restarting the application. When XML copies are enabled, verify the filename and the duplicate lookup against the same record. Test the clinic's daylight saving transitions where applicable.
4. Investigate any historical timestamps already written on a mismatched system. Correcting the configuration affects subsequent writes. Preserve the source, ledger and archive history and obtain a reviewed reconciliation plan before changing any clinical timestamp.

The revised row adapter tests the **actual reserved second** against the same transaction connection before an XML-bound append. If the driver or the database changes the instant or the wall time, the transaction fails with a specific HTTP 503 message. The old record remains readable. A repeated autumn clock hour is ambiguous if the driver resolves the reserved timestamp to the other occurrence. In that case, check both instants before retrying. The legacy filename has no offset. With XML disabled the row adapter retains the database timestamp path.

## What to check after saving

The row adapter compares the reserved second with the database projection twice on the same transaction connection. It tests the JDBC parameter before insertion, then selects both `UNIX_TIMESTAMP(formEdited)` and `CAST(formEdited AS CHAR(19))` alongside the saved answers by chart and new ID. A changed instant or clinic-local time aborts the transaction before any archive callback or receipt. The distinction matters on installations with a trigger that rewrites timestamps.

To exercise the guard, use an isolated copy and a synthetic chart. Enable XML, save a baseline revision and capture the row IDs, ledger receipts and XML bytes. In this copy only, install a test trigger that shifts the edit time one second for a designated synthetic value. Submit it through the ordinary editor. Expect HTTP 503 and an explicit edit-time warning. Check that the previous revision still reopens, and that the row list, receipts and archive bytes are unchanged. Remove the test trigger and discard the copy.

The WCB **Save and Bill** check needs its own synthetic chart. Use a local installation with external billing disabled. Verify the saved form ID in the billing selector and compare the patient, service date, diagnosis, fees and practitioner list against the recorded report and eligible providers. Close the billing window without submitting. Reopen the WCB report, check the billing tables for changes, and verify that other patients' records did not change.

## Confirm XML restore eligibility separately

Use a disposable restore database. Never assume a working editor implies the legacy ZIP uploader accepts the table. In these trials, 52 XML names across 45 tables matched the saved SQL rows at clinic-local precision. The Java import registration check admitted 48 files. The other four belonged to direct forms with no matching `encounterForm` rows. An unregistered entry can roll back the entire upload.

Run this read-only check in the target schema for those forms. Check every other actual archive table against the site's configuration too.

```sql
WITH direct(form_table) AS (
    SELECT 'formCounseling'
    UNION ALL SELECT 'formInvoice'
    UNION ALL SELECT 'formRhImmuneGlobulin'
    UNION ALL SELECT 'formSelfAssessment'
)
SELECT d.form_table,
       CASE
         WHEN t.TABLE_NAME IS NULL THEN 'Table missing or not visible'
         WHEN t.TABLE_TYPE <> 'BASE TABLE' OR COALESCE(t.ENGINE,'') <> 'InnoDB'
           THEN 'Check transactional storage'
         WHEN COUNT(e.form_value) = 0 THEN 'Registration missing'
         ELSE 'Registered, verify schema and route'
       END AS restore_preflight,
       COUNT(e.form_value) AS registrations
FROM direct d
LEFT JOIN information_schema.TABLES t
  ON t.TABLE_SCHEMA = DATABASE() AND BINARY t.TABLE_NAME = BINARY d.form_table
LEFT JOIN encounterForm e ON BINARY e.form_table = BINARY d.form_table
GROUP BY d.form_table, t.TABLE_NAME, t.TABLE_TYPE, t.ENGINE
ORDER BY d.form_table;
```

For a missing registration, compare the original clinic's approved form registry and deployment configuration before attempting a restore. Confirm the exact controller route, table schema, privileges and visibility in the isolated target. Personal Invoice also needs the [optional table](storage/optional-invoice.sql) if it is absent. Do not create a placeholder route, bypass import restrictions or overwrite an existing table.

Test the approved ZIP on a clean copy, compare every field using the legacy XML conventions and repeat the import to check duplicate handling. Test a failed entry and ensure the whole transaction rolls back. Keep an independent database backup. Legacy XML can collapse SQL nulls to empty text and cannot reconstruct all version pins, receipts, study links, Rh workflows or linked clinical events. This is a separate recovery path from an OSCAR database transfer. A full clinic restore remains a release requirement.

## What the isolated ZIP restore preserved

A separate rehearsal ran the CARLOS importer, DAO and Spring transaction proxy against MariaDB 11.8.10. It used the checked application classes, the original column types, primary keys and the optional Invoice table. The fixture supplied registrations for all 45 tables. It used a 32 KiB InnoDB page and the test hosts' wide-row setting. Eight DDL warnings concerned potential row size. These results apply to the tested values. Validate the target DDL and boundary-length answers on the actual installation.

- The importer accepted all 52 files. Replaying the ZIP and retrying individual files added zero rows. Comparing 13,661 non-ID cells found 1,006 text nulls restored as empty strings. Every other cell matched. The database transfer above preserved those nulls exactly.
- Removing each of the four direct registrations in turn caused a rollback. A missing Invoice table and an incompatible Invoice table each caused a rollback as well. In all six cases the preceding control record was absent after the failure.
- In Toronto on 1 November 2026, 05:30 UTC and 06:30 UTC both produce the filename suffix `20261101013000.xml`. The legacy duplicate lookup cannot distinguish the two occurrences. On an empty target a file from either occurrence restored at the earlier instant. When both were presented, the first file's answers survived. This is an information loss risk for historical XML.

For a repeated hour, keep the source database, the archive and the ledger together. Before any restore, compare the original table, patient, row ID, UTC epoch and answers. Reconcile ambiguous files manually. The XML-enabled row adapter accepted the first occurrence and refused the second in the live driver test. Check the chart and retry after the repeated interval. Never move a clinical timestamp to force it into an unused filename.
