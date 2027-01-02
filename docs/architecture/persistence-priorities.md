# Persistence priorities for release/2026.08

[Investigation #7482](https://github.com/carlos-emr/carlos/issues/7482) at
[`1e1169c15ea`](https://github.com/carlos-emr/carlos/tree/1e1169c15ea8e376943844eb5f79f1373ecf2c23).
These are recommendations for release review based on source and tracker history.
Only the affected deployment or workflow is in scope for each hold. Record the
tested package pair, province, database version and result on the owning issue
before lifting a hold. This review does not certify a deployment.

## What should hold a rollout?

| Scope and owner | Evidence on this branch | Release decision and verification |
| --- | --- | --- |
| Programs-enabled chart saves [#6913](https://github.com/carlos-emr/carlos/issues/6913) · W3B-D03-01 | With programs disabled both save paths skip membership lookup. With programs enabled the legacy branch of `CaseManagementManagerImpl.applyWriterRole` catches a lookup failure and falls back to role 0. A participating transaction may already be rollback-only. Explicit chart and compact saves use `writerRoleForChart`. | **Hold programs-enabled rollout** pending a real Spring transaction test of `saveCaseManagementNote` and `saveCompactNoteRevision`. Exercise valid, absent and invalid programs and a failing lookup. Check the committed revision and audit from another transaction. Require an authorized save or an explicit refusal without partial writes or a late `UnexpectedRollbackException`. |
| Existing databases [#7120](https://github.com/carlos-emr/carlos/issues/7120) | The package invokes `db-rename-schema` and `db-migrate` without establishing a verified restore point first. The default backup repository is local. V1.0.59.30 can retire an opt-out with NULL `deleted`. | **Hold affected upgrades** until a restore from before the first mutation is demonstrated. Rehearse interruption and recovery. Reconcile NULL flags, active opt-outs and `Consent_migration_audit` before and after migration. Stop on lost choices. Track off-host backup guidance separately. |
| Installation and writes [#6892](https://github.com/carlos-emr/carlos/issues/6892) and [#7120](https://github.com/carlos-emr/carlos/issues/7120) | Packaged MariaDB still sets `sql_mode = ""` and `innodb_strict_mode = 0`. The report grants exclude both provider comment columns and restrict `emailAttachment`. Direct PUBLIC grant checks alone do not establish effective access through roles. | **Block unsafe provisioning, unintended reads and lossy writes.** On fresh installs and populated upgrades check failed account creation, inherited grants, shipped reports and role prefix collisions. Round-trip role, eForm, fax ciphertext, IPv6, OAuth, clinical and billing boundary values. Require exact storage or visible refusal. Stage stricter modes after compatibility testing. |
| OSCAR 19 imports [#7399](https://github.com/carlos-emr/carlos/issues/7399) | [#6998](https://github.com/carlos-emr/carlos/issues/6998) explicitly gates offering this upgrade. The CLI pin is 1.6.2. The [import guide](../o19-import-deb.md) still marks the procedure experimental. [#7397](https://github.com/carlos-emr/carlos/issues/7397) tracks eReferral attachment groups. | **Hold this upgrade path** until the signed CLI and EMR packages work together and #6998 is satisfied. Classify populated stable-only tables, keep the pinned 2020 source covered and rehearse both Ontario and BC. Reconcile source, live and archived rows, medication values, linked documents and labs, then open the charts. A fresh schema can miss these differences. |
| Date precision and clinic time [#7482](https://github.com/carlos-emr/carlos/issues/7482) | `CarlosDataSource` preserves an explicit MariaDB timezone or supplies the JVM default. [#7177](https://github.com/carlos-emr/carlos/issues/7177) closed without adopting the design. Neither [#7208](https://github.com/carlos-emr/carlos/pull/7208) nor [carlos-ctl #51](https://github.com/carlos-emr/carlos-ctl/pull/51) merged. | **Block a lossy transfer or incorrect timestamp.** Defer system-wide conversion. Before promising FHIR precision, distinguish civil `DATETIME`, absolute `TIMESTAMP`, partial dates and placeholders. Check actual session zones on pooled checkout and reuse, independent reports, CDS, CLI and Flyway. Round-trip DST gaps and overlaps, epoch boundaries and partial dates without inventing precision. |

Use the [supported MariaDB versions](../database-schema-management.md#database-engine-requirement--mariadb)
for qualification, including 11.4 and 11.8. Strict migration CI alone cannot show how
a packaged write behaves.

### Check released migrations

[#7473](https://github.com/carlos-emr/carlos/pull/7473) recorded the beta 10
and 11 migrations in `scripts/flyway-released-migrations.txt`. All 11 available
2026.08 beta tags matched by path and normalized checksum at this revision.
Beta 12 ships the same 131 migrations as beta 11. A migration can be recorded
under an earlier or later tag that shipped the same content.

Before promotion, fetch the full release history and tags. Compare the local
list with published releases so a partial checkout cannot hide missing tags.
The loop checks each beta's SQL and Java migrations against the ledger without
writing files. Repeat for other published tags on this line. The final tests
compare the ledger to the working tree and verify ordering.

```sh
(
  set -e
  tags=$(git tag --list --sort=version:refname '2026.08.0-beta*')
  test -n "$tags" || { echo "No 2026.08 beta tags found" >&2; exit 1; }
  for tag in $tags; do
    node scripts/flyway-record-release.js --check "$tag"
  done
  node --test scripts/flyway-upgrade-check.test.js scripts/flyway-migration-order.test.js
)
```

Stop on a mismatch. If a published migration is missing from the ledger,
confirm the tag and review the additions from `node scripts/flyway-record-release.js <tag>`.
Restore edited published files from the release and put corrections in a new migration.

## Fixes to keep under regression coverage

| Finding | Branch evidence | What must remain true |
| --- | --- | --- |
| OHIP read-only audit (#6913, W2B-D03-01) | [#7014](https://github.com/carlos-emr/carlos/pull/7014) · `LogAction.addLogSynchronous` uses `persistInNewTransaction` for read-only callers. | Simulation and claim generation for an unattached patient succeed and the audit persists. |
| Teleplan Send [#7129](https://github.com/carlos-emr/carlos/issues/7129) | [#7748](https://github.com/carlos-emr/carlos/pull/7748) · `TeleplanBatchSendServiceIntegrationTest` | Another transaction can obtain the connection and batch lock during the external exchange. |
| Registry rebuild [#7137](https://github.com/carlos-emr/carlos/issues/7137) | [#7827](https://github.com/carlos-emr/carlos/pull/7827) · `DxAssociationRebuildDaoIntegrationTest` | A concurrent chart diagnosis survives the rebuild. |

## Incremental work after 2026.08

1. Under [#5693](https://github.com/carlos-emr/carlos/issues/5693), follow the
   [form migration order](../form-persistence-migration.md#remaining-slices).
   A record can depend on JDBC through `FrmRecordHelp` without importing
   `LegacyJdbcQuery`. Move callers before removing the shared storage methods.
2. Under [#2249](https://github.com/carlos-emr/carlos/issues/2249), review
   [the transferred #5960 scope](https://github.com/carlos-emr/carlos/issues/2249#issuecomment-6902691175)
   per overload. Search production Java, JSPs and fragments including static imports.
   Check supported external modules and reflective callers before removal.
   `queryResultsCaisi` has no other in-tree production reference at this revision.
   Remove its `CaisiResult`, tests specific to the retired API and matching SpotBugs
   exclusion together once compatibility is established. Bound report cursors,
   `DBHelp`, operator-supplied Jasper label SQL, the restricted Query by Example
   account and request/worker cleanup have separate lifetimes. Preserve their
   [session and ownership rules](persistence-boundaries.md).
3. Schedule provider consolidation (#592 under #2249) for the next development
   cycle. First compare callers and results for `dao.ProviderDao` (named SQL,
   `providerSuperDao`), `PMmodule.dao.ProviderDao` (`providerDao`),
   `daos.ProviderDAO` and `daos.security.SecProviderDao` (`secProviderDao`).
   Preserve provider identifiers, site and role filtering, inactive lookups and
   legacy result shapes. Move one caller group at a time behind a typed service.
   Check XML references, JSP lookups and external callers before retiring any bean.
4. Keep DAO wiring changes separate from provider behavior. Production already
   has one JPA context. `AbstractDaoImpl` and `AbstractJpaDao` are two base classes.
   Pair each of the 27 exclusion filters in `spring_jpa.xml` with its registration
   before moving it to scanning. Verify bean names, unique resolution, transaction
   proxies, exception translation and rollback before consolidating base methods.
   For #1997 under #2249, prove JPA flush, JDBC visibility and rollback in the full
   test context before retiring its `sessionFactory`, `hibernateTemplate` and
   `TransactionAwareDataSourceProxy` together with obsolete dual-flush guidance.

Keep [chart fetch plans](chart-fetch-plans.md) as the completed caller audit.
Use #6668 for workflow latency, #7580 for case-note formulas and #7622 for
remaining fetch plans. Require detached-reader and query-count checks when
changing a mapping.

## Deferred schema normalization

Keep #3152 under #2249 in the icebox until strict-mode compatibility (#7120)
and populated provincial import parity (#7399) are stable. Targeted fixes for
proven truncation can proceed independently. Before normalizing identifiers,
flags, amounts or dates, profile each domain for collisions, NULLs, sentinels
and precision loss. Plan one forward Flyway migration and backfill with its
entity, DAO, caller and import changes. Compare values and relationships before
and after and rehearse restore. [Flyway owns DDL](../database-schema-management.md).
Keep V1 frozen and production `hibernate.hbm2ddl.auto` disabled.
