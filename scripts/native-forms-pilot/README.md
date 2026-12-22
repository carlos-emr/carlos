<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->
# Rourke 2009 isolated storage and workflow rehearsals

**Use only a disposable local environment with synthetic records.** This kit tests Ontario and British Columbia history in a detached build. Keep its WAR, catalog, database and staged package out of clinical installations. The regular CARLOS build, migration set and release catalog remain unchanged. The licensed form content stays in the separate Rourke repository under its own terms.

The 1,227-column legacy row exceeds InnoDB’s column limit. This experiment preserves the original Aria or MyISAM table behind a read projection. It appends each new revision to one InnoDB header and four linked guide tables under the same transaction as its receipt. The host checks the actual storage contract, chart, record ownership, release provenance and current revision before accepting edits. The five physical tables are compiled into the adapter. A form file cannot change them. The screen uses the Questionnaire, layout and report files.

The overlay and patch are separate from the shipped sources. The patch registers the adapter in the copied registry, closes the legacy writer fallback, checks graph access, accepts historical PDF asset names and requires all five physical targets in the copied ledger. The four old page links open the combined guide. The detached legacy Rourke XML writer returns HTTP 503 because it cannot carry the complete history. Legacy XML restore refuses the partition, its archive and the physical write tables before any replay or insert. If the site requires XML copies (`save_as_xml=true`), the guide is visibly read-only and outstanding saves fail before writing. The optional [CDS rehearsal](CDS.md) reads physical tables separately.

## Build an isolated copy

Use Linux with Git, Python 3.10 or newer, Java 25 and the normal CARLOS Maven build prerequisites. Start from a reviewed checkout with its build inputs tracked. The script copies current working files from the tracked build paths, including any local modifications. Review local changes first. It excludes existing WARs, ignored files, repository metadata and credentials. Choose a plain external path whose parent exists. The target must be new, outside both checkouts.

```sh
CARLOS=$(git rev-parse --show-toplevel)
KIT="$CARLOS/scripts/native-forms-pilot"
RBR=/path/to/carlos-forms-rourke/rourke-2009
RUN=/tmp/carlos-2009-rehearsal
python3 -B "$KIT/test_prepare.py"
python3 -B "$KIT/prepare.py" --source "$CARLOS" --package "$RBR" --target "$RUN"
(
  cd "$RUN/application" &&
  mvn -B -ntp package -Dgroups=unit -Dtest='NativeWideVisit*UnitTest,NativePartitionUnitTest'
)
```

The detached copy includes the tracked `dependencies-lock.json`. Maven checks this lock during validation. The preparer records the source commit in the copy’s `.mvn/maven.config` as `-DbuildNumber` because the detached directory has no Git metadata. It refuses a checkout whose HEAD changes during the copy. Local tracked modifications can still differ from the recorded commit, so use a clean checkout for reproducible results.

The preparer has no database connection. It refuses an existing target, a changed wiring patch or an unverified release. It checks the review manifest and every listed file, adjusts the Ontario pilot capabilities in the staged copy, updates only their manifest digest, and verifies the exact pilot manifest and catalog. The source package remains in review. A later release needs a fresh compatibility review and new test vectors.

Package release `2.0.1` declares the version 1 native Questionnaire profile in `meta.profile` as `https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0`. The Questionnaire version follows the package release. The clinical edition remains 2009. A fresh rehearsal accepts only this versioned package. Keep prior detached results bound to their original builds. Leave their ledgers unchanged. Historical OSCAR records are still read from the original table with their original values.

| Verified input or output | SHA-256 |
| --- | --- |
| Review manifest | `e66e3881d9c118861df388c8668abd354b27897557fa2c63d8fcfc2c09278818` |
| Questionnaire in both packages | `dc118fe6b7a2e163af502e35cc55b62a1abdf5c15ee4e1a0615c9fbef5abc8a7` |
| Pilot manifest | `7a66fcd1d8f9ad9ea6b2216c973c41d6ed059b2ad9648bbf82608f5e70a7c03b` |
| Pilot catalog | `945c10be33f9b62e7e38a9206d13955d9ad112c9db1347559faa7cb1ce076737` |
| Ordered SQL contract | `22e129ae8cf9562382509ec5b2a7d9db364380509b2f6e6d64debb8cb079b68a` |
| BC OSCAR 19 physical contract | `2c4e10915db3370d58b84a536bb091133d58ffacd5f9b5cd4dda55715a164a84` |

Expect 31 JUnit cases. The registry tests use the sibling staging directory, load exactly one route, check 1,217 field bindings, pin the historical release and refuse superseded writers. They compare the 176, 192, 214 and 242 placements on the four guides, account for all 414 bindings without direct placements and exercise each BC-only flag with a null, zero, one and an unrecognized value. Additional cases cover initial selections on new visits, explicit clears and replacements, untouched historical answers, aliases, chart ownership, accepted and declined chart updates, stale proposals, fixed-width postal prefixes, translated shortcut labels, line endings, snapshots, continuation reports, physical targets and unrelated ledger behavior. A failed preparation may leave an incomplete directory. Keep the failure log and use a fresh target.

## Combined guide behavior

The detached profile in `overlay/src/main/resources/native-forms/rourke2009-spread.properties` lists the four aliases in guide order, the two fields with physical wrapping and a linked chart capability. The adapter verifies its checksum and the field bindings. The profile supplies no executable code, database query or URL. The licensed Questionnaire, combined editor, release identifier and original source rows stay unchanged.

* Opening `formrourke2009p1` through `formrourke2009p4` scrolls horizontally to the requested panel after layout. All four guides share one canonical editor. The scroll keeps historical warnings in view.
* A linked `formGrowth0_36` revision on the authorized chart adds a shortcut between the action buttons and graph links on both bars of every guide. The first guide uses the translated CARLOS message. The other guides display “Growth Chart Avail”. Confirm the shortcut opens the same patient. Check an empty history and a different chart as negative cases. The two graph links remain separate.
* Only edited `c_birthRemarks` and `p1_pConcern2w` answers use browser-measured hard wrapping. The sparse patch carries CRLF and the reopened textarea displays LF. The standalone Chromium test compares both controls with legacy physical wrapping across widths and manual line breaks. No answer acquires a permanent request parameter.

## Guide III in historical reports

Keep the original `assets/oscar19-page3.pdf` in the licensed package for provenance and checksum verification. Its damaged Roman font hides clinical labels and its bold character map corrupts text extraction. The pilot renders every revision with `assets/page3.pdf` from the same pinned 2009 edition. This restores the labels and rights notices while preserving the original drawing instructions, all 214 placements, the answers and their history. Continuation headings identify the OSCAR 19 source when applicable.

The registry test compares the decoded drawing operations in the two standalone copies and the combined third page. It also renders a blank historical report and compares both its pixels and extracted text with the intact guide. For a populated replay, check the saved values, printed labels, dates and continuation entries on the same record before and after the correction. Treat missing fonts, omitted labels or extraction warnings in generated reports as failures.

## Populated history rehearsals

Use a new external target and a different disposable MariaDB 11.8 instance for each run. The two-chart rehearsals and the single-chart browser run use different fixtures and database guards. All times below use UTC. The original edition remains installed separately in the licensed package.

| `--source-profile` | `-Dpilot.profile` | Original physical table | Fields |
| --- | --- | --- | ---: |
| `carlos-on` | `CARLOS_ON` | Ontario Aria, utf8mb4_general_ci | 1,227 |
| `carlos-bc` | `CARLOS_BC` | BC MyISAM, utf8mb4_general_ci | 1,227 |
| `oscar-on` | `OSCAR_ON` | OSCAR 19 Ontario MyISAM, latin1_general_ci | 1,227 |
| `oscar-bc` | `OSCAR_BC` | OSCAR 19 with 5040 BC schema, MyISAM, latin1_swedish_ci | 813 |

The table must match the original engine, ordered type, nullability, collation, primary key, auto-increment and update-time metadata. Ontario OSCAR uses 75 text fields for which CARLOS has mediumtext capacity. On the BC OSCAR profile, 525 keys have direct counterparts. The canonical projection supplies SQL nulls for the 702 missing keys on archived rows. No original column is changed or dropped.

The other 288 BC flags stay on the immutable source row. Their original identifiers and tri-state values appear on the historical screen and PDF and follow descendants through the chart-bound source links. A new record with source zero has no inherited answers. The shared `Ok` companions identify 279 topics with existing package headings. Nine flags have no matching topic and retain their original keys. A historical `No` never populates a newer “Concerns” or “Not discussed” choice. The disclosure preserves unrecognized values explicitly and cannot be posted as an answer. Clinical review of all BC wording and the nine remaining labels is required before a release.

### Initial choices on a new 2009 visit

In the original browser trials, editing only the birth remarks on a fresh form stored all 347 initial “Not discussed” selections in the 1,227-column OSCAR 19.5036 Ontario and stock CARLOS BC tables. The OSCAR 19.5036 installation with the 5040 BC schema has no columns for these selections. Both original editors run `setDefaultValues()` whenever a page opens. They can therefore show checked choices on an old visit even where the database contains no answer.

The detached 2009 adapter restores the first-save behaviour only for the pinned package and a new visit (`source == 0`). The earlier pilot treated every initial selection as a visual hint and lost these choices on reopening a new record. The preview and the first save now use the same copy of the draft. The package identifies one initial radio in 347 of its 351 groups. A replacement or explicit clear takes priority over the initial choice. The other four groups remain unanswered unless edited.

Each verified historical record in the current rehearsal opens from its stored values. Reopening or saving an unrelated edit must preserve absent columns, SQL nulls, cleared groups, conflicts and unrecognized values. A missing historical choice is never inferred from the current screen. This adapter never backfills historical rows. The shared renderer keeps its existing treatment of visual hints. A storage adapter must explicitly opt in to first-save initial choices.

Keep the original rows, generated revisions, screenshots and reports inside the protected synthetic trial. A save receipt identifies the chart and revision. Keep it with the trial evidence and never include patient details, draft text, credentials or request bodies in diagnostics.

### Reviewing a changed chart

The earlier 2009 editor replaced the name, birth date and forward sorting area from the current chart and reminded the clinician to save. The detached editor offers these changes for review on the latest editable visit. Declining preserves the recorded identity. Accepting stages the proposed values for a manual Save or Save and Exit. The server checks the current chart again under the patient lock and refuses a stale proposal. A later manual edit to the forward sorting area takes precedence. The browser cannot submit its own name or birth date. Opening a visit, viewing history and printing a stored report leave all revisions intact.

Use a separate disposable synthetic chart for this check. Save a visit, correct the chart and reopen the visit. Decline once and verify an unrelated save retains the original identity. Accept on the next opening, change the chart in a second session and verify that Save refuses the stale update without losing the draft. Reopen and explicitly accept the current proposal. Check the new revision and compare the older visit and its saved report with the original evidence. Never use a real patient for this test.

### Unresolved BC identifiers

The following identifiers must remain unlabelled in the rehearsal. A Boolean item with the same identifier in the 2006 Questionnaire does not establish clinical meaning for this edition. Verify the original BC source, age, intended meaning and printed wording independently before proposing any label.

| Guide | Original BC identifiers |
| --- | --- |
| I | `p1_pkuThyroid1w`, `p1_hemoScreen1w`, `p1_hepatitisVaccine1w`, `p1_hepatitisVaccine1m` |
| II | `p2_tb6m`, `p2_hepatitisVaccine6m` |
| III | `p3_antiHB9m`, `p3_hemoglobin9m`, `p3_hemoglobin12m` |

### Confirmed OSCAR BC save regression

In a disposable OSCAR 19.5036 installation using the 5040 BC schema, we seeded the 288 source-only fields on one synthetic revision. In ascending identifier order the values cycled through SQL `NULL`, `0`, `1` and `7`, with 72 of each. We changed only the birth remarks in the original browser form. The save returned HTTP 200 and preserved the parent, but all 288 fields on the new revision became zero. This changed 216 answers without a warning. The original editor exposed none of these fields.

The rehearsal repeats this exact value pattern on the latest generated BC revision. A remarks-only save must preserve every flag through its same-chart ancestor. Check the raw state, the historical disclosure and the PDF before and after the save. The value `7` must stay visible as unrecognized. A new record must start without inherited flags. The rehearsal cannot reconstruct answers lost to earlier saves in the source application.

### Two-chart procedure

1. Create the two-chart target with the setup below. For the isolated CDS option, see [CDS.md](CDS.md).
2. Provision a fresh, isolated `carlos_rourke_rehearsal` database with the physical source table from the chosen profile, an empty CARLOS ledger from `V1.0.59.100__native_form_ledger.sql`, InnoDB demographic table and a single positive security number for provider `999998`. Set up exactly two synthetic charts `555005` and `555006` named Sam DEMO. Run all SQL with the application stopped, no concurrent writers and batch abort on the first error. Discard the disposable database after any error because DDL commits implicitly.
3. For generated history, the source must be empty. Seed three synthetic revisions, then install the read projection and five transactional tables. Expect `READY`, `734017`, `3`. Verify the current release pin on each chart. The seed includes accented text, a quoted apostrophe, null, blank and whitespace values. The first two BC rows have 96 each of unrecorded, zero and selected source-only flags. The latest BC row carries the four-state regression case above.

```sh
HISTORY=/tmp/carlos-2009-bc-history
python3 -B "$KIT/prepare.py" --source "$CARLOS" --package "$RBR" \
    --source-profile oscar-bc --target "$HISTORY"
mariadb --defaults-file="$LOCAL_SETUP_OPTIONS" --protocol=tcp --host=127.0.0.1 --port=13658 \
    --batch --skip-reconnect carlos_rourke_rehearsal < "$HISTORY/seed-history.sql"
mariadb --defaults-file="$LOCAL_SETUP_OPTIONS" --protocol=tcp --host=127.0.0.1 --port=13658 \
    --batch --skip-reconnect carlos_rourke_rehearsal < "$HISTORY/install-history.sql"
```

For a separate OSCAR replay, start from a new database with the same two demo charts. Preserve both revisions created through the original GUI in a fresh table, using chart `555005`, provider `999998`, name `DEMO, Sam`, birth date `2026-01-16`, IDs 1 and 2 and the successive birth remarks `Routine delivery` and `Review and update`. Use **only** `install-captured.sql` on those rows, omitting both seed and generated-history scripts. Expect `READY`, `2`, `2` and run the same test with `-Dpilot.captured=true`. Preserve the exact source rows for comparison outside the repository.

Each installer checks the owner, row count, timestamps, expected empty destinations and physical schema before renaming the source. It compares all 1,227 projected values per revision to the archive with null-safe binary comparisons. It commits release receipts and the transition from `PREPARING` to `READY` together after those checks. An interrupted installation requires a fresh trial. The original archive is never updated.

### Verify revision numbering

Run each generated file in one connection with writers stopped. Before renaming the source, the installer reads the next ID from MariaDB and checks it against the largest stored ID and the signed integer range. It preserves gaps left by deleted revisions and verifies the new header's actual sequence. A missing, exhausted or inconsistent sequence stops preparation. The boundary for identifying archived rows remains the largest stored ID, or zero for an empty archive.

Repeat these cases on each profile in separate disposable instances. The application must remain stopped during setup.

| Before installing | File to run | Expected result |
| --- | --- | --- |
| Run `seed-history.sql`, then `ALTER TABLE formRourke2009 AUTO_INCREMENT=799990` | `install-history.sql` | Three archived rows through 734017. First new revision starts at 799990. |
| Empty source with `AUTO_INCREMENT=799990` and both demo charts | `install-empty.sql` only | `READY`, zero archived rows, zero receipts and next ID 799990. |
| Empty source with a fresh sequence | `install-empty.sql` only | Same zero counts and next ID 1. |
| Populated source supplied to the empty installer or empty source supplied to the history installer | Mismatched installer | Refusal before rename. The original physical table remains intact. |

Inspect `information_schema.TABLES.AUTO_INCREMENT` for `native_rourke2009` before the first insert. A rolled-back trial can advance the next ID. Use only the populated cases for the history JUnit test.

### Check storage and the read-only disclosure

Provide the disposable test account name in `PILOT_DB_USER` and its password in `PILOT_DB_PASSWORD`. Permit metadata reads, test transactions and simulated receipt failures on this isolated instance only. The JDBC test targets the loopback server at port 13658. An optional `-Dpilot.socket=/absolute/path/mysql.sock` selects a local Unix socket with the MariaDB JNA dependency. Run the opt-in JUnit test explicitly. It reads every physical archive cell independently of the compatibility view and checks the generated IDs against both sequences. The standalone Playwright check loads the detached browser component under both host pages’ integrity hashes. It derives the original 288 identifiers and 279 topics from the staged package, rotates four synthetic states through every position and verifies that the nine unresolved topics remain empty. It also checks invalid entries, literal text and the unchanged no-history case. Set `CHROMIUM` to an installed executable when using a system browser.

```sh
(
  cd "$HISTORY/application" &&
  mvn -B -ntp test -Dgroups=rehearsal -Dtest=NativeWideVisitHistoryRehearsal \
      -Dpilot.profile=OSCAR_BC -Dpilot.user="$PILOT_DB_USER"
)
node "$KIT/history.cjs" "$HISTORY"
```

The database checks compare every untouched cell across two generations and verify original parents after both saves. They exercise missing receipts, altered ancestry, stale submissions, an independent new record, the archive write guard and an incomplete installation. The BC check extracts every source identifier and stored state from the PDF on both historical and descendant records. The Spring check uses the real ledger, Hibernate DAO and adapter with a simulated clinician and demographic service. It checks chart authorization, duplicate saves, exact replay, historical read-only mode and transaction rollback. The test leaves no appended records. A failed or rolled-back insert can advance the InnoDB sequence.

## Prepare the single-chart Ontario browser fixture

1. Start a private MariaDB 11.8 instance with an empty temporary data directory. Use the Ontario CARLOS test schema with current migrations, including the shared ledger migration `V1.0.59.100__native_form_ledger.sql`. Use the dedicated database name `carlos_rourke_pilot` and expose it only at `127.0.0.1:13658`. Set the time zone to UTC. Disable external integrations, scheduled writers and exports. Never point this instance at a backup or another database.
2. Use the standard CARLOS synthetic clinician setup with provider `999998` and one associated security record. Use a single synthetic female demonstration chart `555005`, first name `Sam`, surname `DEMO`, birth date `2026-01-16`, postal prefix `K1A`. Give the clinician normal chart and native form permissions. The Ontario Aria table and ledger must both be empty. The fixture refuses any other chart count.
3. Run the generated SQL once with the application stopped. Use a private MariaDB client options file outside both checkouts for the temporary setup account. Run in batch mode and abort on the first error. Avoid `--force` and automatic reconnect. DDL commits implicitly. Discard the entire test environment after any setup error.

```sh
mariadb --defaults-file="$LOCAL_SETUP_OPTIONS" --protocol=tcp --host=127.0.0.1 --port=13658 \
  --database=carlos_rourke_pilot --batch --skip-reconnect < "$RUN/fixture.sql"
```

The SQL verifies the database name and empty source, renames that empty table, creates the synthetic source revision, installs thirteen immutable-row triggers and creates the view. It checks the prepared view and then registers one test receipt. Expect `READY`, `734001` and `1`. The expected row reproduces a synthetic OSCAR 19.5036 browser save, including SQL nulls, blanks and 347 “Not discussed” choices. The fixture cannot migrate a populated database.

4. Use the normal temporary application account in this private schema, with visibility of table and trigger metadata and view definitions. Production privileges remain unresolved. Configure the detached CARLOS test web application at `http://127.0.0.1:13657/carlos` with the two property lines in `$RUN/pilot.properties`. Both paths must be visible to the server. Mount the stage and sibling catalog read-only. Use the detached WAR only. Confirm it uses the isolated database and the expected Questionnaire before running any writes.

## Check the live form

Use Node 22 or later, Playwright from the CARLOS development dependencies, a headed Chromium session, MariaDB client and Poppler’s `pdfinfo` and `pdftotext`. The interactive sign-in avoids stored browser credentials. Use only the local demo account. The DB audit needs a separate mode-0600 client options file with read access only.

For the visual baseline, capture the blank stock form from the unmodified CARLOS Ontario test system with the same synthetic chart, clock, locale, fonts, Chromium version and device scale 1. Use a 1280 × 960 viewport, hidden scrollbars and the Toronto time zone. Capture the complete document and four viewport positions with animations disabled. The stock reference directory must contain the following files.

* `full/rourke-2009.png` for the complete four-guide screen.
* `viewport/rourke-2009.png` at the top left and `viewport/rourke-2009--p2.png`, `--p3.png` and `--p4.png` at the other guide positions.
* Root metadata files `rourke-2009--p2.json`, `--p3.json` and `--p4.json` with HTTP status and actual scroll coordinates. For the original reference these held `{"status":200,"scroll":[1101,2]}`, `[1943,2]` and `[2512,2]` respectively.

```sh
node --test "$CARLOS/scripts/native-forms-pilot-single-chart.test.js"
node "$KIT/acceptance.cjs" "$RUN" "$LOCAL_READ_OPTIONS" "$STOCK_REFERENCE"
```

Sign in once through the local window. The harness checks the synthetic database and pinned package before opening the browser. It writes screenshots, reports and `evidence/result.json` in the private run directory. A repeat requires a fresh instance and target. A changed baseline should be investigated in the captures, including differences in the age label or browser environment. Require all of these results.

* The four blank viewport images and full combined document match stock CARLOS. OSCAR 19.5036 uses pale blue fields, different wrapping and a shorter document.
* Every reopened row matches all 1,217 rendered answers. The archived 1,227 cells remain unchanged, including 14 SQL nulls and 124 empty strings.
* Two edits preserve 1,211 and 1,222 untouched cells. A concurrent stale save returns HTTP 409. A new four-guide record opens at its generated revision. The first append must match the archived next ID. For a retained sequence of 799990 the expected three consecutive appends are 799990, 799991 and 799992. The harness verifies each actual allocation against the chart and ledger before reopening it. All earlier versions are locked. The ledger has four correct release pins and each physical table has three new rows.
* The manual editor sends `X-Native-Manual: 1`. Save returns HTTP 200 and a JSON receipt with the exact chart, revision, action and local reopening URL. Verify the reopened values and ledger before using the revision. A stale HTTP 409 leaves the draft on the same page with a visible error and creates no new revision. A standard form submission without that header still uses its original HTTP 302 redirect on Save.
* Thirteen PDF requests succeed. Preview contains unsaved notes and leaves stored values unchanged. The fresh preview, newly saved row and reopened full report all contain 347 initial choices. The edited report contains 346 after the clinician changes one selection. Saved full reports include four template pages and seven labelled continuations for this vector. Check the two graph types, notes, dates, history and plotted values independently. Confirm that Guide III has all the printed labels and no text extraction warnings on historical and new visits.
* The new record stores `Reviewed after \r\nimport` when the operator types `Reviewed after import`. Reopen the four legacy aliases against the read-only source. Verify alignment, source identity, all answers, and the absence of additional revisions.
* An unknown record is refused. In the isolated test schema, a separate fault test can change the one profile from `READY` to `PREPARING` while no editor is active. Verify the same authorized GET returns HTTP 503, restore only that test profile, and confirm HTTP 200 and an unchanged revision count. End the trial on any discrepancy.

## Earlier detached verification

These synthetic checks used Java 25, MariaDB 11.8.10 and headless Chromium 154.0.8037.57. The host WAR before applying the detached overlay had SHA-256 `3f2d72f2ec0f303028aaa4f27e8401b43f7d7fe93a35172322979b71f1bf699b`. They do not authorize activation or change the clinical routes, licensed package or release catalog.

For the single-chart trial, run `ALTER TABLE formRourke2009 AUTO_INCREMENT=799990` on the empty disposable Ontario table immediately before `fixture.sql`. Both the archive and header retained 799990. Two edits and a new record allocated 799990, 799991 and 799992. A stale edit returned 409. The next header ID was 799993.

Two separate trials imported revisions 1 and 2 from fresh OSCAR 19.5036 Ontario and BC browser saves. After two edits and a new record, all 2,454 Ontario and 1,626 BC source cells were unchanged. The five blank captures matched stock CARLOS in each trial. Populated screens differed, including the read-only BC disclosure.

* The earlier pilot omitted the conditional Growth Chart shortcut and kept `Reviewed after import` on one stored line. Stock Ontario CARLOS inserted a carriage return and line feed before `import` with `wrap="physical"` and 17 columns. These are regression cases for the combined guide checks above.
* Across the three trials, Poppler 25.03.0 extracted all 33 PDFs (196 pages) without warnings. All 264 nonblank Guide III template lines appeared in every full report and preview. MuPDF 1.26.11 reported `invalid marked content and clip nesting` when extracting and rendering each of the 12 graph PDFs and each unchanged `GrowthChartRourke2009*.pdf` template. The eight added graph points in the two import trials were within 0.08 PDF points of expected positions. The graph warnings remain open.

## Recovery after two-chart browser testing

The isolated pilot on CARLOS `90186d0ffb` retained both original visits from each province. Save and Save and Exit returned HTTP 200. A concurrent edit based on an obsolete revision returned HTTP 409. The checks below include a subsequent save and its report. Visible comparisons count repeated observations across visits and actions.

| Province | Imported cells unchanged | Visible answer comparisons | PDFs / pages | Physical cells restored | Cells read through the view |
| --- | ---: | ---: | ---: | ---: | ---: |
| ON | 2,454 | 14,604 | 7 / 39 | 6,228 | 6,135 |
| BC | 1,626 | 14,604 | 7 / 36 | 5,400 | 6,135 |

The same-name restore retained five ledger entries, all 13 write denials, the next archive ID of 3 and the next revision ID of 6 in each province. This evidence predates the v1 metadata update.

## Limits and disposal

For a bounded recovery test, stop the application before taking a consistent backup across storage engines. Restore to an isolated MariaDB instance under the original database name. On MariaDB 11.8 the parsed projection includes database qualifiers. Restoring under a different name changes the projection digest even when all stored rows and the unqualified view SQL match. Keep the original profile and digest intact. Verify the archive, header, four guides, profile, ledger, notes, projection, sequence counters, foreign keys and revision guards before any use. This exercise covers only the partition.

The first live synthetic rehearsal used the prior integrated test WAR. A [second rehearsal](../../docs/native-forms/release-2026.08.md) used the detached kit and repeated the screen, save, conflict, storage and report checks. The results apply to the builds identified in the report. Re-run the acceptance procedure with each host revision. Do not infer PDF identity from the screen comparison. The historical report lacks direct placements for 414 keys. Continuations, old help targets, a fontanelle label and the corrected Guide III printout still need clinical and rights review.

The populated trials use one pinned archive profile and synthetic historical release per database. They do not qualify mixed imports, production grants, concurrent access during a cutover, later release upgrades, chart merges or legacy XML export. Clinical rollout still needs current full-application testing on each profile, approved BC terminology, representative load, interrupted cutover, backups and a restore that includes the archive, all five append tables, the ledger and the profile. Renaming the archive back would hide all appended revisions.

Stop and discard the disposable application and database when checks end. Keep only protected local qualification evidence. Keep existing clinical routes active in normal CARLOS builds.
