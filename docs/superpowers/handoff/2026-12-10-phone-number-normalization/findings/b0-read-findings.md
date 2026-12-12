# Task B0: read-only findings (Steps 3, 5, 6, 8, 9, 10)

Source read: `/home/user/carlos-release` (release/2026.08, HEAD 998bbf0d5) and `/home/user/eformbox`.
Paths below are relative to `carlos-release` unless they say otherwise. No repository was changed.
No patient value is quoted. The only numbers quoted are clinic fax presets from eformbox.

---

## Step 3: tools that assume a migration is a `.sql` file

### Break once the JDBC migration V1.0.59.72 is applied

- `scripts/schema-contract.py`
  - `migration_digest` (L29-35) hashes only `V*.sql`.
  - `export()` (L78-85) raises on a history row whose type is not `SQL`.
  - The expected set (L82-83) is built from `V*.sql` only.
  - `--verify-war` (L129-136) compares only `.sql` entries.
  - Callers: `scripts/ci/run-cds-native-tier.py` (L483-487 for the release-upgrade `--check`, L503-511 for the refresh) and `scripts/ci/verify-flyway-baseline.sh` L99.
- `scripts/ci/CdsReleaseUpgradeProof.java`
  - `packagedMigrations` (L362-370) counts `classpath*:.../V*.sql`.
  - L115-118 `require(applied == packagedMigrations(...), "HEAD_HISTORY_COUNT")` then fails by one.
  - The base side (L143-144, `filesystem:`) is the old release, so it is fine.
- `scripts/ci/run-cds-native-tier.py`
  - `head_migrations` (L328-331) counts `V*.sql`.
  - The expected proof count (L477) is therefore one short.
- `scripts/ci/CdsImportMariaDbBootstrap.java` L66-71 migrates with `filesystem:` locations.
  - The tier's reference databases (`carlos_cds_test` for ON, `cds_full_test` for BC) therefore never run V1.0.59.72.
  - The schema contracts would then be refreshed from databases that were never converted.
  - Fix: add `classpath:db/migration/...`, or a filesystem location for the compiled classes.
- `scripts/lib/deb-upgrade-expectations.py` L29-31 globs `V*__*.sql` under `/usr/share/carlos-emr/schema/migration`.
  - `debian/rules` L247-250 copies only `database/mysql/migration` there.
  - The expected Flyway count and versions miss .72, so `scripts/deb-upgrade-verify.sh` L74 mismatches.
- `scripts/ci/o19_package_lifecycle.py`
  - `shipped_migrations` (L68-76) globs `V*__*.sql`.
  - `resumed_migrations_match` (L78-81, used at L194) requires applied == previous + SQL added, so the extra JDBC row fails it.
- `scripts/lib/flyway-ledger.js`
  - `NAME=/^V(\d+(?:[._]\d+)*)__.+\.sql$/`.
  - `readMigrations` reads only `database/mysql/migration/{common,on,bc}`.
  - If the Java path is appended to `scripts/flyway-merge-order.txt`, `orderErrors` reports "listed but no longer exists" or "not a versioned migration name".
  - If it is not appended, the migration escapes the checks in `scripts/flyway-migration-order.test.js` and `scripts/flyway-upgrade-check.test.js` and the floor check `floorErrors`.
  - `scripts/flyway-record-release.js` (`PREFIX database/mysql/migration/`) would never record it as released.
  - `scripts/flyway-migration-versions.test.js` (its regex requires `.sql`) cannot catch a duplicate of 1.0.59.72.

### Skip .72 without failing (`filesystem:` locations or the SQL client)

- `.devcontainer/db/scripts/populate_db.sh` L22-30 and `.devcontainer/db/scripts/reapply_security_migrations.sh` L15 apply `V*.sql` with the mariadb client.
- `scripts/ci/verify-flyway-baseline.sh`: L84-95 runs the Flyway CLI with `filesystem:` locations, and L109 builds `EXPECTED` from `V*.sql`. It still passes but never exercises .72.
- `scripts/ci/prepare-o19-native.sh` L37 runs the Flyway CLI with `filesystem:` locations.
- The `pom.xml` flyway-maven-plugin (L1897-1898) and `database/mysql/migration/flyway.conf` L17 also use `filesystem:` locations.
- The path filters in `.github/workflows/db-schema-verify.yml` do not include `src/main/java/db/migration/**`. `.github` is write-denied, so this needs a human.

### Coverage gaps (nothing breaks)

- `CdsExportImplementationIdentityService.java` L94-95 hashes `io/github/carlos_emr/carlos/**/*.class`, `cds-export/**/*.json` and `db/migration/**/*.sql`.
  - `db/migration/common/V1_0_59_72__*.class` is outside the identity.
  - Fix: add `db/migration/**/*.class`.
- `scripts/ci/cds_war_manifest.py` L166 classifies only `.sql` under `WEB-INF/classes/db/migration/` as "migration". The Java class becomes "production-class".
  - No consumer breaks.
  - `scripts/ci/test_cds_war_manifest.py` L80-90 pins the classification set.
- `scripts/ci/migration_integrity.py` L10-20 and `release-scope-audit.py` L94-98 (`published-migrations-byte-identical`) guard only `.sql` under `database/mysql/migration`. Once released, the Java migration is unguarded.
- `scripts/migration/o19/generate_manifests.py` L1244-1259 (`carlos_migration_files` globs `V*__*.sql` and parses the SQL text).
  - It is unaffected for schema.
  - If `phone_number_original` is given seed or copy rules, though, `schema-contract.py` `validate_seed_floors` (L44-63) sees the rows that the fresh BC conversion archives.
- `QueryByExampleReportingClassificationUnitTest` L225-235 and `MigrationColumnListContractUnitTest` L133-136 read SQL only.
  - The JDBC migration's INSERTs are not checked by the column-list contract.
  - `PhoneNumberConversion` must name its columns explicitly.
- Unaffected: `scripts/build-demo-additive.sh` L57, `check-demo-additive.sh` L102/L129 and `cds_migration_reapply.py`, which use named files only.

### Fine as is

- `debian/assets/flyway-runner/.../FlywayRunner.java` configures Flyway with its own class loader and `.locations(...)`. carlos-ctl `dbops.py:564` puts `carlos-flyway-runner.jar:WEB-INF/classes:WEB-INF/lib/*` on the classpath, so the class and its dependencies resolve.
- `FlywaySchemaValidator` uses `classpath:`.
- The test harnesses `MariaDbDaoTestContextInitializer` L76-81 and `IsolatedJpaTestDatabase` L82 migrate from `classpath:`.
  - .72 therefore runs in every MariaDB-backed test context, each a fresh database.
  - Cost: the BC directory conversion runs once per BC context.

Affects: Task B28 must change every tool in the first group: schema-contract.py digest, type check, expected set and verify-war; CdsReleaseUpgradeProof; `head_migrations`; CdsImportMariaDbBootstrap locations; deb-upgrade-expectations; o19_package_lifecycle; and flyway-ledger.js plus its four users. It should also add `db/migration/**/*.class` to the CDS identity, update cds_war_manifest and its test, and extend migration_integrity / release-scope-audit to the Java file. It should accept that the devcontainer SQL-client paths and the filesystem Flyway CLI paths skip .72. The db-schema-verify.yml path filter needs a human (`.github` is write-denied).

---

## Step 5: form-record columns filled from a contact field

The candidate set is confirmed: 29 columns in the ON contract (30 counting `formreceptionassessment.doctorPhoneExt`) and 31 in BC, all narrower than 40.

### Filled from a contact field: widen to 40

**ON: 15 columns in 8 tables**

| Table.column | Now | Filled by |
|---|---|---|
| `formBPMH.familyDrPhone`, `familyDrFax` | varchar(15) | `BpmhForm2Handler` L452-453 (specialist) or L458-459 (Contact `workPhone`/`fax`), saved L354-355 |
| `formConsult.cl_phone`, `cl_fax`, `p_phone`, `t_phone`, `t_fax` | varchar(16) | `FrmConsultantRecord` L78-79 (clinic), L68 (`demographic.phone`), L97-98 (specialist). `formConsultant.jsp` L102-103, L172/182, L228-230 |
| `formCounseling.cl_phone`, `cl_fax`, `p_phone` | varchar(16) | `FrmCounselingRecord` L72-73. `formCounseling.jsp` L118-119, L191-193 |
| `formIntakeInfo.phone` | varchar(20) | `RehabStudyFormService` L88-89. Entity `FormIntakeInfo` L262 `columnDefinition="varchar(20)"` |
| `formLabReq.phoneNumber` | varchar(20) | `FrmLabReqRecord` L77. `formlabreq.jsp` L484 |
| `formLabReq07.phoneNumber` | varchar(20) | `FrmLabReq07Record` L92. JSP L583 |
| `formLabReq10.phoneNumber` | varchar(20) | `FrmLabReq10Record` L86. JSP L690 |
| `formMentalHealth.c_homePhone` | varchar(10) | `FrmMentalHealthRecord` L68 |

**BC: 15 columns in 7 tables.** These are the same tables without formLabReq07/10, plus `formBCINR.c_phone1` and `c_phone2` (varchar(20)). Those two are filled by `FrmBCINRRecord` L116-117 and L136-137; `formbcinr.jsp` L444/447 sets maxlength 30.

### Excluded: typed by the user, never written, or already wide

- Typed by the user:
  - `formBCINR.c_phone3`
  - `formDischargeSummary.phoneNumber1-4` (varchar(30), maxlength 25)
  - `formMentalHealthForm1.telephoneNumber` and `faxNumber`
  - `formRhImmuneGlobulin` `famPhy*` and `refPhy*`
  - `formreceptionassessment.contactPhone`, `doctorPhone` and `doctorPhoneExt`
  - `formIntakeInfo.contact`
- Never posted: `formCounseling.t_phone` and `t_fax`.
- Unreferenced: `formWCB.w_phone` (no code references formWCB).
- Already `text`: `formBCHP` `pg1_phone`, `mdPhone` and `emergContactPhone`. Only their boxes limit them: `FrmBCHPRecord` L66 fills `formbchppg1.jsp` L579-615, maxlength 15.
- Other prefilled phone columns (formBCAR*, formBCBirthSumMo*, formBCNewBorn*) are varchar(60/70).
- `labPatientPhysicianInfo` holds lab data, not form data.

### Row size

All of these tables are InnoDB, DYNAMIC and utf8mb4. Widening adds 80 bytes per column for 20→40, 96 for 16→40, 100 for 15→40 and 120 for 10→40.

| Table | Server max row (bytes), before → after | InnoDB inline estimate after (limit 8126 at 16K page) |
|---|---|---|
| formBPMH | 397 → 597 | 708 |
| formConsult | 5865 → 6345 | 2554 |
| formCounseling | 5865 → 6153 | 2362 |
| formIntakeInfo | 2739 → 2819 | 877 |
| formLabReq | 2145 → 2225 | 2304 |
| formLabReq07 | 16243 → 16323 | 5972 |
| formLabReq10 | 17034 → 17114 | 6403 |
| formMentalHealth | 3113 → 3233 | 3064 |
| formBCINR | 8053 → 8213 | 6830 |
| demographicArchive (40) | 10575 → 10735 | — |
| providerArchive (40) | 3253 → 3333 | — |
| demographic (32) | 10655 → 10751 | — |

No table exceeds the 65,535-byte server limit or the 16K-page inline limit. The packaged server config `debian/assets/mariadb/60-carlos-emr.cnf` uses a 16K page, `innodb_strict_mode=0` and dynamic rows. The devcontainer and CI use a 32K page.

Affects: Task B7 widens exactly these 15 ON and 15 BC columns (17 distinct column names in total). It must also change `FormIntakeInfo` L262 `columnDefinition` to `varchar(40)`. It must not touch the typed or already-wide columns above. The `formBCHP` boxes (maxlength 15) belong to B13/B14, not to B7.

---

## Step 6a: `phoneComment` in the CDS import and export

- No CDS element writes `phoneComment`.
- On import it arrives only as a carried CARLOS `demographicExt` property (a NewCategory record).
  - `CdsDemographicCarriedValuesResolver` L242-266 restores it as stored.
  - It skips keys that elements already wrote: `phoneKeys` holds `hPhoneExt`, `wPhoneExt` and `demo_cell` (`CdsDemographicPersister` L231-236).
  - `CdsDemographicPersister` L505-518 persists `dto.properties()`.
  - Elements write `hPhoneExt`, `wPhoneExt` and `demo_cell` at L494-503, and `phone`/`phone2` at L466-467.
- On export, `CdsExportDemographicPhonesMapper` L118-140 `carryPopulated` carries every visible, populated non-phone key, `phoneComment` included.
  - An empty row is marked `PROPERTY_KEY_OF_AN_EMPTY_EXTENSION` (L121-131).
  - `CdsExportDemographicSupportingMapper` L458-480 writes the entries.
- Other writers: `DemographicAddRecord2Action` L378, `DemographicEditVersion` L143/150, and REST `DemographicConverter` L118/211.

Affects: Tasks B23/B24 must append each CDS note, and each "as received" line, to `phoneComment` alongside the NewCategory carry. The resolver's skip-set must not drop a converted note. The export already carries `phoneComment` through `carryPopulated`; confirm the empty-row marker still works after B10 stops writing empty rows.

## Step 6b: whether the REST patient record carries every `demographicExt` key

Yes.
- `GET /demographics/{id}` (`DemographicService` L327-333) and `GET /basic/{id}` (L525-529) call `DemographicManagerImpl.getDemographicExts` L300-316.
- That calls `DemographicExtDaoImpl.getDemographicExtByDemographicNo` L98-110: JPQL with no key or hidden filter.
- `DemographicConverter` L214-219 maps every row (key, value, hidden) through `DemographicExtConverter` L54-63.
- `/summary` (L621-636) exposes only `demo_cell`, as `alternativePhone`.

Affects: Task B21 can rely on `extras` carrying every key (`phoneComment`, the preference key and the extensions), so whatever B10/B20 store is visible to REST callers as is.

## Step 6c: whether a reader depends on an empty `demo_cell`, `hPhoneExt` or `wPhoneExt` row

No functional reader requires one. Differences:
- `DemographicEditVersion.of` L231-235 digests the row value and `key_id`; null and "" differ.
  - Adding or removing an empty row changes the version token.
  - An edit form opened before the conversion is refused once as stale.
- `OscarChartPrinter` L413-434 prints the "Cell Phone:" and " ext:" labels only when a row exists (cosmetic).
- `PreventionReporting.jsp` L349-351 uses `getExtraValue` (`Demographic.java` L1495-1501), which returns "" when the row is missing. A row whose value is NULL throws an NPE at `hExt.isEmpty()`, so no row is safer than a NULL row.
- REST `DemographicService` L424/591 sets the contact phone to "" or null depending on whether a row exists.
- `OscarAppointmentDaoImpl` L1040-1065 uses LEFT JOIN, and `DemographicDaoImpl` L795-797 and L879-881 use EXISTS ... LIKE. Both tolerate a missing row.
- `DemographicUpdate2Action` L218-228 recreates a row (value "" or null) for every edited key on every save.

Affects: Tasks B10/B12 may stop writing empty rows. They must never write a NULL value into an existing row. The conversion (B25) should tell the operator that an edit form open across the upgrade is refused once.

## Step 6d: whether a disabled Master Record phone box is omitted from the request

Yes, and today that clears the stored value.
- `edit-form-personal.jsp` L939-976 renders the box with `getDisabled(...)`; `DemographicEditHelper.getDisabled` L58-64 emits `disabled="disabled"` when the property `demographic.edit.<field>=disabled` is set.
- A disabled box is not posted.
- `DemographicUpdate2Action.applyForm` L393-394 calls `setPhone(request.getParameter("phone"))`, which writes null.
- For extension keys, L218-228 builds `new DemographicExt(..., key, null)`, and L297-301 saves it over the existing row id.
- The `*Orig` hidden fields are posted but unused, apart from `usSignedOrig` at L223.
- `phoneComment` is a textarea and is never disabled.

Affects: Task B12 must treat a missing parameter as "unchanged" (keep the stored value) for `phone`, `phone2`, `hPhoneExt`, `wPhoneExt` and `demo_cell`, and not run the reader on it. This fixes an existing clearing bug, which the PR should mention.

## Step 6e: REST, SOAP or CDS length limits under 36

- The CDS XSD `src/main/resources/cds-import/schema/EMR_Data_Migration_Schema_DT.xsd` L589-614 limits `phoneNumber` to maxLength 25 and `phoneExtension` to maxLength 5. The OMD and HRM (`ontariomd_hrm_dt.xsd` L531-554) XSDs have the same limits.
- Export caps of 25: `CdsExportDemographicMapper` L587, `CdsExportPersonalContactMapper` L417, `CdsExportPharmacyMapper` L375.
- Import caps:
  - `CdsDemographicPersister` L876-877 (extension 5; phoneNumber, areaCode, number and exchange 25).
  - `CdsDemographicCarriedValuesResolver` L356 (25) and L646 (`PHONE_MAX_LENGTH`).
- `Demographic.PHONE_MAX_LENGTH = 20` (L92, validated L364-365) is enforced by REST `DemographicService` L654/700/802-811 and by the form actions.
- No `@Size` or `@Length` limits appear on REST or SOAP transfer objects (SOAP `DemographicTransfer` has none).

Affects:
- Task B21 must raise or replace `PHONE_MAX_LENGTH` 20, which otherwise refuses a valid readable number with an extension.
- Tasks B23/B24 must handle two CDS limits:
  - A CDS extension is limited to 5 characters, but stored extensions can be up to 10 digits. A longer extension goes into the note, not the element.
  - A CDS `phoneNumber` is limited to 25 characters: fine for a number without its extension. Never put the extension inside `phoneNumber`.

---

## Step 8: preset fax numbers in eformbox

- Scope: `/home/user/eformbox`, covering .html, .htm and .js files on disk plus members of 550 zips. 536 zip HTMLs are not byte-identical to any file on disk.
- Mechanisms counted:
  - `otherFaxInput.value=` literals, including inside `setFaxNo`, `setTimeout` and onclick;
  - `$("#otherFaxInput").val(...)`;
  - `<option>` values of `#faxnumList` and `#otherFaxSelect`;
  - `recipientFaxNumber` value attributes.
- 923 occurrences in all, 458 in distinct files:
  - `otherFaxInput.value=`: 378
  - `faxnumList` option: 43
  - `recipientFaxNumber` value: 37
- 264 distinct values and 402 distinct (template, value) pairs.
- Indirect: One Vascular Imaging copies 10 `Location_Fx` literals, all dashed NANP numbers. Consult Reply copies from a field (`reffax`), not a preset.

Shapes (all occurrences / distinct files): `999-999-9999` 469/232; `99999999999` 408/203; `9999999999` 20/10; empty 10/5; `9-999-999-9999` 8/4; `(999)9999999` 2/1; `9 999 999 9999` 2/1; `999-` 2/1; `999-9999-9999` 2/1. Two values carry surrounding whitespace. There are no international numbers.

**Not one whole number: 2 distinct cases (4 occurrences):**
1. `expected-death-in-the-home-ontario-edith-form/EDITH_Expected_Death_In_Home/EDITHexpecteddeathinhome.html` L105: `'705-'`. A copy is under `National_Forms/Clinical_Specialty_Forms/Other_Specialties/...`.
2. `ruxience-rituximab-pr-pfizerflex-psp-formulaire-dinscription-2021/.../Ruxience_(rituximab)_PR_Pfizerflex_PSP_Formulaire_dinscription_2021.html`: `'833-9588-3539'` (11 digits, a typo). A copy is under `National_Forms/Medication_Management/Patient_Support_Programs/...`.

**Empty presets: 5 distinct (10 occurrences).**
- Live: `paxlovid-rx-ontario/Paxlovid/Paxlovid.html` L232 (`value=""`), and the two zips `ontario-general-public-health-eform/GeneralPublicHealthRequisitionONv4.2.zip` and `...WELL.zip`.
- Commented out: Roam_Health L553 and One_Vascular L645.

**No shipped template carries its own `otherFaxInput` element**, visible or hidden, on disk or in a zip.
- `src/main/webapp/.../faxControl.js` L7-23 creates a hidden one.
- `recipient()` (L50-77) reads `otherFaxInput`, `otherFaxSelect`, `faxnumList` and `recipientFaxNumber`.

CARLOS's own generators write the same pattern:
- `eformGenerator.jsp` L1043-1049 writes `setTimeout('document.getElementById("otherFaxInput").value="<faxno>"',1000)`.
- `visualEformEditor.jsp` L2809 imports a preset with `/"otherFaxInput"\)\.value="([\d-]*)"/`, which accepts digits and dashes only. A spaced or bracketed preset is not imported.

Affects: Tasks B15/B16 must accept every shape above through the fax reader. The PR lists the 2 bad presets and treats the empty presets as "no number" without an error. B13/B15 need not handle a visible template `otherFaxInput`; the hidden one from `faxControl.js` is the only one. If B15 changes how the generator writes a preset, the `visualEformEditor.jsp` regex must still read it back.

---

## Step 9: the MariaDB tiers, and how a test gets its JDBC settings

There are two separate mechanisms.

**A. The CDS native tier** (`scripts/ci/run-cds-native-tier.py`, run by `cds-import-native.yml` L75 and `cds-transfer.yml` L66).
- Tests read their JDBC settings from a properties file named by a system property:
  - `-Dcds.test.properties=<private>/jdbc.properties` (ON `carlos_cds_test`);
  - `-Dcds.ledger.test.properties` (ledger database);
  - for a coordinated shard, also `-Dcds.export.test.properties` and `-Dcds.export.test.documentRoot`.
- The file (L448-453) holds `jdbcUrl=jdbc:mariadb://<host>:3306/<db>?...`, `jdbcUser` and `jdbcPassword`.
- Command: L521-540.
- Example: `CdsImportLedgerMariaDbIntegrationTest` L54-58 is `@Tag("integration") @Tag("mariadb") @EnabledIfSystemProperty(named = "cds.ledger.test.properties", matches = ".+")`.
- Registration:
  - Without a shard, add the class to the hard-coded `CLASSES` tuple (L53-65).
  - With a shard, add it to `scripts/ci/cds-coordinated-test-classes.json`, a unique JSON list resolved under `src/test/java` (L77-103). Direction comes from the package or name: `.cdsexport.` or `CdsExport*` means export, `.cdsimport.` means import, anything else is shared.
  - Optionally add it to `REQUIRED_CASES` (L67-75).
  - `verify_native_test_results` refuses skipped or missing suites.
- Its databases are built by `CdsImportMariaDbBootstrap` with `filesystem:` locations, so .72 does not run there (Step 3).

**B. The DAO tier** (`CarlosTestBase` + `MariaDbDaoTestContextInitializer`, run by `.github/workflows/maven-project.yml` L418-470).
- Settings come from environment variables, not a system property: `CARLOS_TEST_MARIADB_DAO=true`, `CARLOS_TEST_MARIADB_URL`, `CARLOS_TEST_MARIADB_SCHEMA=generated|flyway`, `CARLOS_TEST_MARIADB_PROVINCE=on|bc`, `CARLOS_TEST_MARIADB_USER` and `CARLOS_TEST_MARIADB_PASSWORD` (initializer L35-61).
- With `flyway`, each context gets a fresh database migrated from `classpath:db/migration/common` and `classpath:db/migration/<province>` (L76-81, `sql_mode=''`, plus `innodb_strict_mode=0` for BC). V1.0.59.72 runs there.
- `FormBPMHDaoPersistenceIntegrationTest` is **not** `@Tag("mariadb")`. It is `@Tag("integration") @Tag("dao") @Tag("form")`, extends `CarlosTestBase` (`@Tag("spring-context")`), and runs on H2 by default.
  - It reaches V1.0.59.60 on MariaDB only because it is named in the explicit `-Dtest=` lists of the "Flyway schema" ON (L431-438) and BC (L445-452) lanes, both with `-Dgroups=spring-context | mariadb-native`.
- The established pattern for a Flyway-only physical test is `@Tag("flyway-schema")` + `@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")` + `extends CarlosTestBase`. Example: `LegacyLabNativeMariaDbIntegrationTest` L19-23. The "generated" lane excludes `flyway-schema`.
- A new class runs on MariaDB only once its name is added to those `-Dtest=` lists in `maven-project.yml`. `.github` is write-denied, so that needs a human.

Affects:
- Task B7's `PhoneSchemaMariaDbIntegrationTest` should follow pattern B (`CarlosTestBase`, `flyway-schema`, env-var gate) rather than `@Tag("mariadb")`. Its name must be added by a human to the ON and BC Flyway lanes of `maven-project.yml`; otherwise it never runs on MariaDB. The same applies to the physical tests in B8 and B25-B29.
- Only CDS tests (B23/B24) belong in the CDS tier: `CLASSES` or `cds-coordinated-test-classes.json`, gated by `cds.test.properties`.
- B28 must also make that tier's bootstrap run .72 (Step 3).

---

## Step 10: how a static browser fixture and its test are registered

- Runner: `scripts/ci/run-ci-browser-fixtures.py`.
- Contract: `docs/testing/release-2026.08-ci-browser-fixtures.json` (default `--contract`, L135), `schemaVersion` 1, 21 fixtures.
- Workflow: `.github/workflows/script-regressions.yml`, run steps L118-176.

To add one fixture:
1. Write the test as `scripts/<id>.js`.
   - Its name must contain `browser`, `playwright` or `fixture` (`workflow_commands` L22-25).
   - Run it as `node scripts/<id>.js`, or `node --test scripts/<id>.js` for named cases.
   - It must launch the locked Chromium (`require('playwright')` with `getLaunchOptions` from `scripts/lib/playwright-harness`) and close it.
   - Static markup is loaded with `page.setContent(...)` from a file under `scripts/fixtures/...`, as in `scripts/eform-select-prefill-fixture-check.js` L45-71 (with the `nosemgrep` justification on each `setContent`).
2. Add a step `run: node scripts/<id>.js` to `script-regressions.yml`, after the Playwright install. The order of `run: node ...` lines must equal the contract's order (L50). This is in `.github`, so a human must add it.
3. Add a contract row (L38-49):
   - `id` = the file stem;
   - `command` = `["node", "scripts/<id>.js"]` or `["node", "--test", ...]`;
   - `source`;
   - `sourceSha256` = sha256 of the .js file;
   - `minimumAssertions` (int ≥ 1);
   - `requiredCases`, the exact test names, present if and only if `--test` is used.
4. Update the contract's `workflowSha256` to the sha256 of the edited `script-regressions.yml` (L34).
5. Raise `assertEqual(len(selected), 21)` in `scripts/ci/test_ci_browser_fixtures.py` L175 to 22. Update "defines 21 fixtures" in `docs/testing/release-2026.08-verification.md` L317.

How assertions are counted: `scripts/ci/observe-fixture-browser.cjs` counts only `node:assert` calls whose stack frame is in the fixture source file itself (L18). Assertions inside helpers do not count toward `minimumAssertions`. The runner checks the source is unchanged before and after, and that every launch is the locked Chromium and disconnected (L55-92). A `--test` fixture must pass exactly the `requiredCases`, with none skipped.

Plain Node tests (`scripts/*.test.js`) are discovered by `scripts/run-node-release-tests.js` L9 (`readdirSync(...).filter(f => f.endsWith('.test.js'))`) and need no registration. Name the browser fixture `*-browser-check.js`, not `*.test.js`, so it does not also run there.

Affects: Task B13 creates `scripts/carlos-phone-input.test.js` (auto-discovered), plus a separate browser fixture, e.g. `scripts/phone-input-browser-check.js`, with `scripts/fixtures/phone/phone-input-fixture.html` loaded by `setContent`. It must:
- write the `node:assert` calls directly in that file;
- add the contract row and the new `workflowSha256`;
- bump the count in `test_ci_browser_fixtures.py` and the verification doc.

A human must add the `script-regressions.yml` step (`.github` is write-denied); the contract's `workflowSha256` must be computed after that edit. The contract file name carries the release (`release-2026.08-`): check on the develop branch which contract file is current before editing.
