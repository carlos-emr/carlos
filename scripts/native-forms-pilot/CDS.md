<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->
# Rourke 2009 CDS export rehearsal

Use an isolated build and a disposable MariaDB 11.8 instance containing only synthetic records. This experiment covers CARLOS CDS 5.2 data-summary Reports. The production catalogue continues to require the original physical table. A partitioned database paired with the production reader fails the source gate.

## What the reader checks

The preparer verifies the supplied storage asset, release, host patch, Java sources, CDS catalogue and both physical schema digests. It creates a separate pair of CDS descriptors in the detached application. The Flyway contracts in the checkout are unchanged.

| Historical table used in the rehearsal | Source argument | CDS argument | Archived columns |
| --- | --- | --- | ---: |
| CARLOS Ontario, Aria | `carlos-on` | `carlos` | 1,227 |
| CARLOS British Columbia, MyISAM | `carlos-bc` | `carlos` | 1,227 |
| OSCAR 19 Ontario, MyISAM | `oscar-on` | `oscar-on` | 1,227 |
| OSCAR 19 British Columbia, MyISAM | `oscar-bc` | `oscar-bc` | 813 |

* The existing CDS read lock moves to the physical archive. The capture reads every source column, including the 288 BC-only answers absent from the compatibility view. Historical latin1 text is converted reversibly to UTF-8 before measuring, hashing, paging and reading byte ranges.
* The header and four InnoDB guide tables share the existing repeatable-read transaction. Each guide is owned through its header ID. Each revision has one report, with a single chronological sequence across the archive and mounted IDs. Field assessments retain physical row identities.
* Preflight and direct partition reads verify the ready profile, projection fingerprint, immutable triggers, archive boundary, ledger release and same-chart ancestry. Incomplete records, unattached guides and inconsistent ownership stop export. No provenance or operational metadata is rendered as clinical content.

## Reproduce in a separate environment

Use the prerequisites and source paths in [README.md](README.md). Choose one row from the table and a fresh output directory for each run.

```sh
CARLOS=$(git rev-parse --show-toplevel)
KIT="$CARLOS/scripts/native-forms-pilot"
RBR=/path/to/carlos-forms-rourke/rourke-2009
RUN=/tmp/carlos-2009-cds-ontario
python3 -B "$KIT/test_cds.py"
python3 -B "$KIT/prepare.py" --source "$CARLOS" --package "$RBR" --target "$RUN" \
  --source-profile carlos-on --cds-profile carlos
```

1. On the disposable server create an empty `cds_export_test` with `utf8mb4_general_ci`. Load the matching provincial CARLOS schema from a schema-only copy of a fully migrated, disposable development database. Use the exact reviewed native source definition for `formRourke2009` when rehearsing an OSCAR profile. Preserve its original collation and engine. The scripts reject a different shape. Do not use an existing chart database.
2. Create only the two synthetic patients and the matching security identity in this database. Retain the source table's original `AUTO_INCREMENT` even if the schema-only dump has a high next ID and no rows. The append fixture uses the header's generated ID for all four guides and the receipt. The tests compare that ID with the archive's sequence. Point `CLIENT` to a private MariaDB client settings file for the disposable server.

```sh
set -eu
mariadb --defaults-extra-file="$CLIENT" cds_export_test <<'SQL'
INSERT INTO demographic(demographic_no,first_name,last_name,lastUpdateDate) VALUES
  (555005,'Sam','DEMO',NOW()),(555006,'Sam','DEMO',NOW());
INSERT INTO security(security_no,provider_no) VALUES(555009,'999998');
SQL
for fixture in cds-seed-history cds-install-history cds-append-fixture
do
  mariadb --defaults-extra-file="$CLIENT" cds_export_test < "$RUN/$fixture.sql"
done
```

3. Prepare a private, untracked Java properties file at `$RUN/export.properties`. Set `ownedDisposableDatabase=true`, `jdbcUrl=jdbc:mariadb://localhost:3306/cds_export_test` with the correct local port, `jdbcUser` and `jdbcPassword`. The disposable account needs the normal CDS read and lock privileges, visibility of trigger and view definitions, and update access to the synthetic ledger for the negative test. Run the two tests alone on that instance.

```sh
(
  cd "$RUN/application"
  mvn -B -ntp test -Dgroups=integration -Dtest=CdsExportPartitionMariaDbIntegrationTest \
    -Dcds.export.test.properties="$RUN/export.properties"
)
```

Require two executed tests with zero failures, errors or skips. The positive case compares every selected historical field with MariaDB, checks the two patients independently, joins all four guides, renders assessed PDFs and validates the XML. The negative case changes the synthetic revision's parent to the other chart, checks rejection through both entry points and restores the fixture link. The tests use the existing CDS database-name and ownership checks. Discard the entire isolated environment after the run or after any preparation error.

## Remaining qualification

These tests cover the report capture and rendering path. They do not qualify a live conversion, a rollback, service-scale lock duration, concurrent saves, merged-chart package delivery, CDS import, or the separate legacy Rourke XML export. A demographic merge records membership and leaves each source chart's owner intact. End-to-end merge and unmerge tests remain necessary. The detached application blocks legacy XML generation while the XML format cannot carry every source-only answer. Keep this binding out of production pending those checks and a reviewed migration path.
