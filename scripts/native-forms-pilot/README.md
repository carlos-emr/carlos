<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->
# Rourke 2009 isolated Ontario rehearsal

**Use only a disposable local environment with synthetic records.** This kit tests one historical Ontario schema. Keep its WAR, catalog, database and staged package out of clinical installations. The regular CARLOS build, migration set and release catalog remain unchanged. The licensed form content stays in the separate Rourke repository under its own terms.

The 1,227-column legacy row exceeds InnoDB’s column limit. This experiment preserves an Aria archive behind a read projection. It appends each new revision to one InnoDB header and four linked guide tables under the same transaction as its receipt. The host checks the actual storage contract, chart, record ownership, release provenance and current revision before accepting edits. The five physical tables are compiled into the adapter. A form file cannot change them. The screen uses the Questionnaire, layout and report files.

The overlay and patch are separate from the shipped sources. The patch registers the adapter in the copied registry, closes the legacy writer fallback, checks graph access, accepts historical PDF asset names and requires all five physical targets in the copied ledger. Other writers, migration sources and CDS are outside the pilot.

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

| Verified input or output | SHA-256 |
| --- | --- |
| Review manifest | `a0121b608931c8bae939538d31217d1a51f7d016b981d4466499b56f2f852ab9` |
| Pilot manifest | `bce7169ba20efb66e995d2f77acbcf642f5e5addabedc46abb2d4b9c315d0da0` |
| Pilot catalog | `7d2b34c5dbbe9e1d84647d3d11f1ef649ab763a661bb393b75da12fe779a794e` |
| Ordered SQL contract | `22e129ae8cf9562382509ec5b2a7d9db364380509b2f6e6d64debb8cb079b68a` |

Expect ten JUnit cases. The registry test uses the sibling staging directory, loads exactly one route, checks 1,217 field bindings, pins the historical release and refuses superseded writers. The remaining cases cover snapshots, continuation reports, physical targets and unrelated ledger behavior. A failed preparation may leave an incomplete directory. Keep the failure log and use a fresh target.

## Prepare disposable data

1. Start a private MariaDB 11.8 instance with an empty temporary data directory. Use the Ontario CARLOS test schema with current migrations, including V86. Use the dedicated database name `carlos_rourke_pilot` and expose it only at `127.0.0.1:13658`. Set the time zone to UTC. Disable external integrations, scheduled writers and exports. Never point this instance at a backup or another database.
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
node "$KIT/acceptance.cjs" "$RUN" "$LOCAL_READ_OPTIONS" "$STOCK_REFERENCE"
```

Sign in once through the local window. The harness checks the synthetic database and pinned package before opening the browser. It writes screenshots, reports and `evidence/result.json` in the private run directory. A repeat requires a fresh instance and target. A changed baseline should be investigated in the captures, including differences in the age label or browser environment. Require all of these results.

* The four blank viewport images and full combined document match stock CARLOS. OSCAR 19.5036 uses pale blue fields, different wrapping and a shorter document.
* Every reopened row matches all 1,217 rendered answers. The archived 1,227 cells remain unchanged, including 14 SQL nulls and 124 empty strings.
* Two edits preserve 1,211 and 1,222 untouched cells. A concurrent stale save returns HTTP 409. A new four-guide record opens as revision 734004. All earlier versions are locked. The ledger has four correct release pins and each physical table has three new rows.
* Eleven PDF requests succeed. Preview contains unsaved notes and leaves stored values unchanged. Saved full reports include four template pages and seven labelled continuations for this vector. Check the two graph types, notes, dates, history and plotted values independently. The historical third page has a damaged ToUnicode map and may produce three extraction warnings. Retain the warnings for review.
* An unknown record is refused. In the isolated test schema, a separate fault test can change the one profile from `READY` to `PREPARING` while no editor is active. Verify the same authorized GET returns HTTP 503, restore only that test profile, and confirm HTTP 200 and an unchanged revision count. End the trial on any discrepancy.

## Limits and disposal

The first live synthetic rehearsal used the prior integrated test WAR. A [second rehearsal](../../docs/native-forms/release-2026.08.md) used the detached kit and repeated the screen, save, conflict, storage and report checks. The results apply to the builds identified in the report. Re-run the acceptance procedure with each host revision. Do not infer PDF identity from the screen comparison. The historical report lacks direct placements for 414 keys. Continuations, old help targets, a fontanelle label and a corrected accessible page III still need clinical and rights review.

The British Columbia OSCAR 19.5040 schema has 288 source-only columns and lacks 702 Ontario columns. This pilot does not support that profile. CDS currently requires an approved physical base table, primary key and stable snapshot. Relaxing the table check can silently exclude rows. A future reader needs an approved archive and partition contract, snapshot and provenance checks, including every historical release. Other open items include import and export validation, chart merges, legacy aliases, source-only responses, grant separation, release upgrades, representative load, interrupted cutover, backups and a tested restore. Renaming the archive back would hide all appended revisions.

Stop and discard the disposable application and database when checks end. Keep only protected local qualification evidence. Keep existing clinical routes active in normal CARLOS builds.
