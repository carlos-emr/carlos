# Task B7 report: wider columns, InnoDB, the archive table

Status: **DONE_WITH_CONCERNS**
Branch `claude/phone-normalization-2026.08` in `/home/user/carlos-release`. One commit, not pushed:

- `b33ed2a5c feat: widen phone columns and add the archive of originals`

All of it went into one commit, the brief's first message. A separate commit for the regenerated contracts and catalogue would not pass CI by itself: the catalogue count test, the schema-contract check and the crosswalk `--check` all depend on the migration and the entity edits. The controller added two docs commits (f134dd50f, 8030bbc26) on top of 02b59ffe9 while I worked, and my commit sits on those.

## What was implemented

1. **Migration** `database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql` (new, written through the shell).
   - **Step 1.** The 14 contact tables are converted to InnoDB with the V1.0.59.37 information_schema pattern: demographic, demographicExt, provider, property, clinic, site, Contact, professionalSpecialists, pharmacyInfo, billingreferral, billing_on_3rdPartyAddress, Institution, Facility and program.
   - **Step 2.** `carlos_widen_phone_71(tbl, col, target_width)`, modelled on V1.0.59.63. It is created under a strict sql_mode, and the session mode is restored afterwards.
     - It leaves a column alone when the column is missing, is a text type, or is already wide enough.
     - It raises an error for a non-character type, a generated or auto column, or a foreign key on either end.
     - It keeps the type, charset, collation, nullability, default (including a `'?'` default, read through `HEX(DEFAULT())`), comment and column CHECK.
     - It has no `ALGORITHM` clause, and it is dropped at the end.
     - Called at 32 for the 20 contact columns. `Contact.workPhoneExtension` is deliberately left at 10 because it holds only the extension digits; see the concerns.
     - Called at 40 for `demographicArchive.phone`/`phone2`, `providerArchive.phone` and the 17 form columns from B0 step 5.
   - **Step 3.** `CREATE TABLE IF NOT EXISTS phone_number_original` with the contract's columns and indexes, `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci`.
2. **Grants.** I added the row `('phone_number_original', 'restricted', NULL, 'Copies of phone and fax values, including values from restricted tables (professionalSpecialists, property)')` to `carlos_report_grants.sql`, in sorted position. I also added `"phone_number_original"` to `QueryByExampleSqlValidator.SECURITY_SENSITIVE_TABLES` and to the mirror fixture `QueryByExampleSqlValidatorUnitTest.EXPECTED_SECURITY_SENSITIVE_TABLES`.
3. **Entities.**
   - `Demographic.PHONE_MAX_LENGTH` changed from 20 to 32.
   - These `@Column(length)` values changed from 20 to 32: `Demographic.phone`, `Demographic.phone2`, `Provider.phone` and `SecProvider.phone`.
   - No other contact column had a narrower explicit length.
4. **A consequence outside the entities.** `CdsDemographicNativeDto.Phone` had a hard-coded `bounded(number, 20)`. The CDS import persister now accepts numbers up to `PHONE_MAX_LENGTH`, and the CDS XSD allows 25 characters, so a 21–25 character number would have hit `DEMOGRAPHIC_PREPARED_TEXT_INVALID` and failed the import. I changed the bound to `Demographic.PHONE_MAX_LENGTH`. The DTO is pinned in the crosswalk review, so I re-recorded its hash (see Step 6).
5. **Test adjustments.**
   - `CdsCoreProjectionUnitTest`: the overflow test used a 25-digit number, which is now within the column. It is now named `shouldMapUnambiguousPhoneTypesAndExtensions_withSchemaMaximumNumberInNativeColumn` and asserts that the number the schema allows is stored. Components combine to at most 12 characters, so the persister's `> PHONE_MAX_LENGTH` guard can no longer be reached from a document that passes the schema. It is left in place as a defence.
   - `CdsExportSourceCatalogueUnitTest`: the expected counts changed from 513 / (460, 493) to 514 / (461, 494).
6. **Developer reset.**
   - `.devcontainer/db/scripts/populate_db.sh` runs `TRUNCATE TABLE phone_number_original` after loading `development.sql`, with a comment explaining why.
   - `.claude/commands/carlos-dev/resetsql-developer.md` gained the matching step.
7. **`[widths]` emptied** in `src/test/resources/policy/phone-mapping-pending.txt`, keeping the section header. `[mapping]` is untouched; `PhoneMappingPolicyUnitTest` passes, and no mapping line passes early.
8. **CI lanes.** `PhoneSchemaMariaDbIntegrationTest` is appended to the `-Dtest=` lists of the ON and BC "Flyway schema" lanes in `.github/workflows/maven-project.yml`, through the shell. Those are the only two lines changed in `.github/`.
9. **README and merge order.**
   - `database/mysql/migration/README.md`: V1.0.59.71 is listed, the highest migration is now V1.0.59.71, V1.0.59.72 is noted as reserved for the conversion, and the next available version is V1.0.59.73.
   - `scripts/flyway-merge-order.txt`: one appended line.

### The test: `src/test/java/io/github/carlos_emr/carlos/phone/PhoneSchemaMariaDbIntegrationTest.java`

- Tier B: it extends `CarlosTestBase`, carries `@Tag("integration") @Tag("flyway-schema")`, and runs when `@EnabledIfEnvironmentVariable(CARLOS_TEST_MARIADB_DAO=true)`.
- Its fixtures live in a scratch schema, `carlos_test_phone71_<uuid>`, which is dropped in a `finally`. The fixture numbers are 519-555-0101..0105.
- It has seven tests:
  - narrow columns widen and keep nullability, default, comment and charset;
  - a column already 32 or wider is left alone;
  - InnoDB widens in place, with the same `TABLE_ID`;
  - a MyISAM contact table is converted to InnoDB;
  - a form table missing in that province is skipped;
  - applying the migration twice changes nothing, both on the fixture and on the context's Flyway database, and the procedure is gone afterwards;
  - the archive table has the contract's columns, auto_increment, engine, collation and indexes.

## TDD

RED (ON), with the migration moved aside. The command was the same as for GREEN below.

```
Tests run: 7, Failures: 7
```

Five tests failed because the migration was not on the classpath. The twice-applied test and the archive test failed because the table was absent. The log is at `/tmp/claude-0/s/554167326118/scratchpad/b7-red-on.saved.log`.

GREEN, run for each of ON and BC against the scratch MariaDB 11.8.10 on 127.0.0.1:3311:

```
CARLOS_TEST_MARIADB_DAO=true CARLOS_TEST_MARIADB_URL='jdbc:mariadb://127.0.0.1:3311/' CARLOS_TEST_MARIADB_SCHEMA=flyway \
CARLOS_TEST_MARIADB_PROVINCE=<on|bc> CARLOS_TEST_MARIADB_USER=root CARLOS_TEST_MARIADB_PASSWORD= \
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest=PhoneSchemaMariaDbIntegrationTest \
'-Dgroups=spring-context | mariadb-native' -Dtest.forkCount=1 [-Dcarlos.test.schema.expected=flyway  (ON)]
```

- **First GREEN run:** 7 tests, 1 failure. My index assertion expected `PRIMARY` first, but information_schema orders index names case-insensitively, so `phone…` sorts before `PRIMARY`. I made that assertion order-independent.
- **Second GREEN run:**
  - ON: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS.
  - BC: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS.
  - The output had no warnings or errors except the usual Maven and Ant plugin notices.
  - No `carlos_test_phone71%` schema was left on 3311.

## Step 9 and other checks (all after the final edits unless noted)

| Command | Result |
|---|---|
| `mvn -o test -Dtest='PhoneFieldsContractUnitTest,QueryByExample*UnitTest,MigrationColumnListContractUnitTest,FlywaySchemaValidatorUnitTest,CdsExportSourceSchema*,CdsExportSourceCatalogueUnitTest,PhoneMappingPolicyUnitTest,Phone*UnitTest,CdsCoreProjectionUnitTest,CdsDemographic*UnitTest,CdsCareContactUnitTest,CdsExportDemographic*UnitTest,DemographicConvertedFieldLimitsUnitTest,DemographicFieldLengthUnitTest,DemographicCustFieldLengthUnitTest,ReportingGrantListUnitTest,ReportingConnectionServiceUnitTest'` | **743 tests, 0 failures, 0 errors**, BUILD SUCCESS. An earlier run found the QBE fixture mismatch and the CDS DTO bound, both fixed above. |
| `python3 scripts/ci/test_package_lifecycle.py -v` | 47 tests OK |
| `python3 scripts/ci/test_mariadb_report_evidence.py -v` (reads the workflow) | OK |
| `node --test scripts/flyway-migration-order.test.js` | pass 5, fail 0 |
| `python3 scripts/cds-spec-crosswalk.py --check` | passes, after the re-record below |
| `python3 scripts/schema-contract.py --verify-files` | rc 0 |
| `python3 scripts/verify-cds-export-source-catalogue.py` | 514 explicit table rulings verified |
| `CARLOS_CTL_SRC=/home/user/carlos-ctl python3 -m unittest discover -s scripts/migration/o19/tests -t .` | 328 tests OK (22 skipped) |
| node tests: flyway-migration-versions 3, flyway-upgrade-check 7, demo-dataset-contract 81, demo-seed-layouts 9, devcontainer-strict-sql-mode 5, deb-upgrade-snapshot 66, debian-build 27, deb-install-completion 27, demographic-edit-update 19 | all pass |
| `bash -n .devcontainer/db/scripts/populate_db.sh` | OK |
| `debian/assets/tests` (unittest discover) | 429 tests run. Two modules failed only because of this environment: a discover import path problem, and the default javac being 21. Rerunning them with JDK 25 left 4 failures, all `restic` not installed. Nothing here relates to B7. |

## Generators (Step 6)

- **Schema contracts** (`database/mysql/schema-contract/on.json`, `bc.json`).
  - Produced by `scripts/ci/CdsImportMariaDbBootstrap.java` followed by `scripts/schema-contract.py`, then `--check`, against a second scratch MariaDB 11.8.10 that I started on port 3312.
  - That server was configured like the native tier: 32K page, snapshot isolation, utf8mb4_general_ci, the tier's database names. I stopped it at the end; 3311 was not touched.
  - `run-cds-native-tier.py --refresh-schema-contracts` itself could not run because no Docker daemon is available.
  - Equivalence proof: with V71 moved aside, this setup regenerated both committed contracts byte for byte. The tier image is 11.8.8; I used 11.8.10.
- **Source-schema descriptors.** I ran `python3 scripts/generate-cds-export-source-schema.py --table <t>` for each changed table that has a descriptor: Contact, demographic, demographicArchive, demographicExt (unchanged), pharmacyInfo and provider. The other changed tables (professionalSpecialists, clinic, billingreferral, Institution, billing_on_3rdPartyAddress, providerArchive and the forms) have no descriptor.
- **Catalogue ruling.** `phone_number_original` is ruled `OPERATIONAL` and placed next to pharmacyInfo. Its ruling note says it holds copies, is not chart data and is not exported. I then ran `python3 scripts/verify-cds-export-source-catalogue.py --refresh-contract-hashes` and verified. The tool also rewrote `clinical_source_catalogue.json`.
- **Crosswalk.** No tool re-records a pin. The mechanism is the `reviewedImplementationSha256` value in `docs/cds-spec-review.json` (the previous commit, 998bbf0d5, used it the same way).
  - I reviewed the two changed pinned files, `Demographic.java` and `CdsDemographicNativeDto.java`. Only the phone width changed, and every field's disposition is the same.
  - I replaced their two hashes, then regenerated `docs/cds-spec-crosswalk.json` with `python3 scripts/cds-spec-crosswalk.py`; `--check` passes.
- **OSCAR 19 manifests.**
  - oscargalaxy.org could not be reached: the TLS connection was reset after the proxy tunnel was set up, for both the bare and the www host. That is the case "the network refused the host".
  - I used the repository's pinned source instead: `scripts/migration/o19/README.md` and `fixtures/PROVENANCE.md` name `https://bitbucket.org/oscaremr/oscar.git` `master` @ `a7900d569d3faf741993e5e1da8c14021bbefede`, which is also the manifest's `O19_SOURCE_COMMIT`. The README says the `OSCAR_19_RC1` tag does not reproduce the shipped manifests.
  - I fetched that commit shallowly into `/tmp/claude-0/s/554167326118/scratchpad/o19-src` and ran nothing from it.
  - `CARLOS_CTL_SRC=/home/user/carlos-ctl python3 scripts/migration/o19/generate_manifests.py --oscar-src …/o19-src --check` returned rc 0.
  - A run without `--check` rewrote all four manifests **byte-identical**, so there is no manifest change. The manifests list column names, not widths, and CARLOS-only tables are not in them.
  - **No `overrides_schema.py` ruling was added.** The overlay has no category for a table that exists only in CARLOS, and its only escape hatch, `NOT_RENAMED_TABLES`, applies only when the twin detector fires (it did not), and a stale entry is rejected.
  - No `--ctl-src` was given, so the carlos-ctl checkout was not modified.
- **`o19-pre-copy-transitions.json`.** `to_contract_sha256` for ON is now `69fe17aa…2d8591` and for BC `496b9ffe…a9acd3`. Both were computed with `o19_package_lifecycle.contract_digest`, the same function the test uses, and `test_package_lifecycle.py` passes.
- **Merge order and README:** updated as described above.
- **Not done:** the coverage-floor and `pathBindings` rows are left to B30, following the precedent of B1–B4.

## Step 5 and the PhoneFields cross-check

- **Record columns.** The record columns filled from a contact field that were narrower than 40 are exactly the 20 `[widths]` lines: 3 archive columns and 17 form columns. These are the same as the list in B0 step 5 (ON: 15 columns in 8 tables; BC: 15 in 7; 17 distinct).
- **No other differences.** Every other filled column was already at least 40: consultation letterhead 50, the formBCAR* forms 60/70/255, `providerArchive.work_phone` 50, and the text columns.
- **Contracts after the change.** Every contact column is at least 32 except `Contact.workPhoneExtension` varchar(10), and every filled record column is at least 40, in both contracts. `PhoneFieldsContractUnitTest` passes with `[widths]` empty.

## Self-review

- Contact columns ≥ 32 and filled record columns ≥ 40 in both contracts: yes, with the one exception noted below.
- `[widths]` is empty.
- The migration is idempotent; the twice-applied test passes on ON and BC.
- The procedure is dropped. `ALGORITHM` appears only in a comment.
- Every regenerated file came from its tool. The two pin hashes and the two transition hashes were set by hand, because that is the only mechanism, and each was checked by its test.
- No phone value is logged anywhere. The fixtures use 555-01XX; the CDS fixture keeps its existing synthetic 25-digit string.
- The test output is clean.

## Concerns

1. **`Contact.workPhoneExtension` stays varchar(10).**
   - It is a PhoneFields contact column, but it holds only the extension digits: the spec says 1–10 digits, and it lists exactly 20 columns to widen.
   - The self-review line "every PhoneFields contact column ≥ 32" is therefore true except for this column.
2. **`FormIntakeInfo.phone` still declares `columnDefinition="varchar(20)"`.**
   - B0 step 5 and progress.md L106 expected B7 to change it to varchar(40). The controller limited entity changes, so I left it.
   - The database column is now 40. The entity line needs a follow-up, for example in B9.
3. **`demographicArchive` and `providerArchive` entity lengths are not changed.** They are not contact columns.
4. **A non-entity change was needed: the bound in `CdsDemographicNativeDto.Phone`.** Without it, any CDS import of a valid document with a 21–25 character phone number throws an exception.
   - `CdsDemographicRelationsDto` still caps the pharmacyInfo `phone1`/`phone2`/`fax` capacities at 20 (`PHARMACY_COLUMNS` and the `Pharmacy` bounds).
   - That is conservative, not wrong, and I left it for a later task to align.
5. **The schema contracts were produced against my own 11.8.10 server, not the tier container on 11.8.8, because Docker is unavailable.** The byte-identical baseline reproduction above is the evidence that the two match. CI's tier job remains the authority.
6. **The OSCAR 19 source came from the repository's pinned Bitbucket commit, not through oscargalaxy.org,** which could not be reached. There is no manifest change and no overrides ruling (the reasons are above).
7. **For B8/V72: the archive can name rows that no longer hold the archived value.** If V72 archives values on a host before an OSCAR 19 import or a demo reload replaces the contact rows, `phone_number_original.row_key` would name rows that now hold different values.
   - The devcontainer reloads are covered by the TRUNCATE.
   - The import path (carlos-ctl) does not empty CARLOS-only tables, and the P0 pristine sweep checks only copy-class tables.
8. **The coverage floor and `pathBindings` are deferred to B30,** as in B1–B4.
