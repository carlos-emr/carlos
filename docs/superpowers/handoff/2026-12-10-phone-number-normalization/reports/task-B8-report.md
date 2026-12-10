# Task B8 report: the converter, its state and the shape check

Status: DONE_WITH_CONCERNS (four interpretation points, listed under Concerns)
Commit: `76b3f3842 feat: add the stored phone number converter and the check at start` on
`claude/phone-normalization-2026.08`. It is in `/home/user/carlos-release` and has not been pushed.

## What was implemented

- **`PhoneStorageState`** holds one volatile reference to an immutable snapshot (status and
  count), so a reader never sees one status paired with another status's count. The default is
  `NO_RUN_RECORD` with a count of 0. It has `active()`, `status()` and `waitingCount()`, plus a
  package-private `set(Status, long)`.
- **`StoredPhoneNumberConverter`** (`@Converter`, not auto-applied) checks its rules in exactly
  the brief's order:
  1. null or `""`;
  2. a value of the stored shape;
  3. a value holding `%` or `_`;
  4. `!PhoneStorageState.active()`;
  5. read with `PhoneReadContext.of(PHONE, SETTER)` and return `stored()` only when the outcome
     is `NUMBER` and `leftoverDropped` is false.

  Anything else is returned as given. `convertToEntityAttribute` returns its argument. The
  Javadoc explains why `%` and `_` pass through: Hibernate 7.4.14 sends LIKE patterns through the
  converter (B0 item 1a), and `_` is a fix-A typo that a setter must not fix.
- **`PhoneColumn`** has five methods:
  - `shown`: null stays null; otherwise `PhoneNumber.fromStored(..).toString()`.
  - `number`: returns the `PhoneNumber` object.
  - `assign`:
    - When nothing is stored and nothing is typed (null, blank, or a placeholder over nothing),
      it returns null for a null argument and `""` otherwise. It makes no other NULL-vs-`''`
      decision.
    - When the value is `unchanged`, it returns `current` (the same reference).
    - Otherwise it reads on `SETTER`: `NUMBER` gives the stored form, `EMPTY` gives `""` (null
      for null), and `REFUSED` gives the typed text.
    - An `EXTENSION` kind is passed to `assignExtension`.
  - `assignExtension`: the same steps over `readExtension(typed, SETTER)`.
  - `unchanged` has three rules:
    1. Fold-equal against `shown(current)`.
    2. Both read as `NUMBER` with `sameNumberAndExtensionAs`; for an extension, the same digits.
    3. `current` is null or blank and `typed` is null or reads as `EMPTY`.
- **`PhoneStorageCheck`**: `Count`, `Result` with `total()`, `notStored(Connection, schemaOrNull)`
  and `runOnRecord(Connection)`.
  - The field set comes from `PhoneFields.contact()`. The field name is the key, the tag or the
    column, as `PhoneFields.find` uses it.
  - **COLUMN and KEY_VALUE** fields use one SQL count each:
    `col IS NOT NULL AND TRIM(col) <> '' AND NOT (CAST(col AS BINARY) REGEXP ?)`.
    - The anchored pattern `^` + `PhoneNumber.STORED_SHAPE` + `$` is bound as a parameter.
      `STORED_SHAPE` is now a package-private constant in `PhoneNumber`, and the Java `Pattern`
      is compiled from the same constant, so the two cannot drift.
    - Key/value rows are matched with `CAST(key AS BINARY) = CAST(? AS BINARY)`.
  - **XML_TAG and DELIMITED_LIST** fields read the column and test each value in Java against the
    same constant.
  - **Identifiers:** they come only from `PhoneFields` and `information_schema.COLUMNS`
    (`TABLE_SCHEMA = COALESCE(?, DATABASE())`). They are backtick-quoted, with backticks doubled,
    and every value is a bound parameter.
  - **Missing tables, columns or key columns** go to `skipped` with a count of 0. Only fields
    with a count above 0 go to `notStored`.
  - `phone_preference` is a SETTING, not a contact field, so it is never counted. The check never
    calls libphonenumber.
  - **`runOnRecord`:** `DatabaseMetaData.getTables` (exact name), then
    `SELECT 1 FROM phone_number_original WHERE kind = ? LIMIT 1` with `'run'`. The kind comes from
    the B7 migration comment ("one row per run (kind 'run', with '*' for table, field and row)").
    A missing table means no run.
- **`PhoneConversionStateLoader`** is constructed with the `DataSource` and has a package-private
  constructor that takes a `Check` seam for the test.
  - `load()` sets `ACTIVE` when a run is on record and the total is 0. It sets `VALUES_WAITING`
    when a run is on record and the total is not 0. Otherwise it sets `NO_RUN_RECORD`.
  - The shape check runs only once a run is on record, so a database that was never converted,
    and H2, run no MariaDB-specific SQL.
  - It catches `SQLException | RuntimeException`, sets the state passive, and logs a WARN with
    the exception's simple class name only (no message, since a driver message can quote SQL).
  - On success it logs one INFO line with the status and the count. It never throws.
- **Spring:** the `phoneConversionStateLoader` bean has `depends-on="flywaySchemaValidator"` and
  `init-method="load"`. It is placed right after the `flywaySchemaValidator` bean, which lives in
  **`src/main/resources/spring_jpa.xml`** (imported by `applicationContext.xml`), not in
  `applicationContext.xml` itself. See Concerns.
- **CI:** `PhoneStorageCheckMariaDbIntegrationTest` was added after
  `PhoneSchemaMariaDbIntegrationTest` in both the ON and the BC "Flyway schema" `-Dtest=` lists
  of `.github/workflows/maven-project.yml`. Only those two lines changed, through `sed`.
- **`PhoneMappingPolicyUnitTest`** now compares the converter with the class literal
  (`convert.converter() != StoredPhoneNumberConverter.class`) instead of the fully qualified
  name, which existed only because the class did not exist yet.

## Files

Main code, in `/home/user/carlos-release/src/main/java/io/github/carlos_emr/carlos/phone/`:
- New: `PhoneColumn.java`, `StoredPhoneNumberConverter.java`, `PhoneStorageState.java`,
  `PhoneStorageCheck.java`, `PhoneConversionStateLoader.java`
- Changed: `PhoneNumber.java` (the `STORED_SHAPE` and `STORED_EXTENSION_SHAPE` constants; no
  change in behaviour)

Configuration:
- `/home/user/carlos-release/src/main/resources/spring_jpa.xml`
- `/home/user/carlos-release/.github/workflows/maven-project.yml`

Tests, in `/home/user/carlos-release/src/test/java/io/github/carlos_emr/carlos/phone/`:
- New: `StoredPhoneNumberConverterUnitTest.java`, `PhoneColumnUnitTest.java`,
  `PhoneConversionStateLoaderUnitTest.java`, `PhoneStorageCheckUnitTest.java`,
  `PhoneStorageCheckMariaDbIntegrationTest.java`, `PhoneStorageStateTestSupport.java`
- Changed: `PhoneMappingPolicyUnitTest.java`

Every brief test is present with the brief's values:
- **Converter class (5):** pass-through when passive; readable number when active; LIKE
  patterns; the form check's other separators (with `fix()` A/A/null, the browser's re-post, the
  dots stored directly, and `604_555_1234` kept on `SETTER`); never clears or drops.
- **`PhoneColumnUnitTest`:** the four `assign` cases plus `shouldKeepTypedText_whenItCannotBeRead`.
- **MariaDB (3):** bytes not collation; keys, tags and list entries per field; a missing column
  reported as skipped.
- **Loader:** `shouldBeActive_onlyWithARunRecordAndNothingWaiting`.

Extras beyond the brief:
- `PhoneColumnUnitTest`: extension assign, and shown/number.
- `PhoneStorageCheckUnitTest`: a key column for every key/value table, the per-field shape, tag
  text, and `total`.
- MariaDB: `shouldFindRunRecord_onlyForARowOfKindRun`.
- Loader:
  - passive on failure (a `SQLException` from the `DataSource`);
  - the log carries the status and count and no number;
  - passive on H2 without the archive table, and no throw on H2 with a run row;
  - the default is passive.

Every test that sets the state resets it in `@AfterEach` through
`PhoneStorageStateTestSupport.reset()` and holds `@ResourceLock(PhoneStorageStateTestSupport.LOCK)`.

## TDD

RED: the brief's unit command, with the tests written and no implementation:
```
cd /home/user/carlos-release && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o -q test -Dtest='StoredPhoneNumberConverterUnitTest,PhoneColumnUnitTest,PhoneConversionStateLoaderUnitTest,Phone*UnitTest,PhoneMappingPolicyUnitTest'
exit=1
[ERROR] COMPILATION ERROR :
[ERROR] .../PhoneConversionStateLoaderUnitTest.java:[13,59] package io.github.carlos_emr.carlos.phone.PhoneStorageState does not exist
[ERROR] .../PhoneStorageCheckMariaDbIntegrationTest.java:[9,59] package io.github.carlos_emr.carlos.phone.PhoneStorageCheck does not exist
[ERROR] .../StoredPhoneNumberConverterUnitTest.java:[21,19] cannot find symbol
[ERROR] .../PhoneColumnUnitTest.java:[22,20] cannot find symbol
... (196 missing-symbol errors; log /tmp/claude-0/s/554167326118/scratchpad/b8-red.log)
```

GREEN: the same command, without `-q`, after the final edits:
```
Tests run: 68, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
(PhoneStorageCheck 4, PhoneNumber 11, PhoneColumn 7, boundary 1, field list 8, StoredPhoneNumberConverter 5,
 take-out 3, PhoneConversionStateLoader 5, mapping policy 1, case file 2, raw reader policy 1, parser 13, PhoneFix 7)
```
Log: `/tmp/claude-0/s/554167326118/scratchpad/b8-green-final.log`. The output has no warnings
from the new files; the remaining WARNINGs are pre-existing deprecations, Ant property notices and
the byte-buddy `Unsafe` notice.

MariaDB 11.8.10 at 127.0.0.1:3311, ON and BC:
```
CARLOS_TEST_MARIADB_DAO=true CARLOS_TEST_MARIADB_URL='jdbc:mariadb://127.0.0.1:3311/' CARLOS_TEST_MARIADB_SCHEMA=flyway \
CARLOS_TEST_MARIADB_PROVINCE=<on|bc> CARLOS_TEST_MARIADB_USER=root CARLOS_TEST_MARIADB_PASSWORD= \
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest=PhoneStorageCheckMariaDbIntegrationTest \
'-Dgroups=spring-context | mariadb-native' -Dtest.forkCount=1 [-Dcarlos.test.schema.expected=flyway  (ON)]
```
- ON: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS
  (`b8-mariadb-on.log`).
- BC: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS
  (`b8-mariadb-bc.log`).
- The test builds each fixture in a scratch schema `carlos_test_phonecheck_<uuid>`. It copies
  every contact table and `phone_number_original` with `CREATE TABLE … LIKE` from the context's
  Flyway schema, so the columns keep their real types and collations, and drops the schema
  afterwards. `SHOW DATABASES` on 3311 afterwards lists only the system schemas and `test`.
- `shouldReportMissingColumn_asSkipped` calls the check from a connection on the context schema
  and names the scratch schema explicitly, so the `schemaOrNull` path is covered.
- **Mutation run (ON):** with `CAST(col AS BINARY)` replaced by a plain `col REGEXP`,
  `shouldCountByBytes_notByCollation` fails, so the byte comparison is proved to matter. The
  file was restored and checked identical with `cmp` (`b8-mutation.log`).

H2 context check:
```
mvn -o test -Dtest='TicklerLinkDaoIntegrationTest,SpringXmlClassReferenceUnitTest,OscarSpringContextLoaderUnitTest,OAuthRestContextIsolationUnitTest,CdsJdbcConnectionTimeoutsUnitTest,JdbcDefaultsWiringUnitTest,WebServiceLoggingAdviceUnitTest'
Tests run: 82, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
```
- `TicklerLinkDaoIntegrationTest` (CarlosTestBase on H2) starts its Spring context. The H2 test
  context (`test-context-full.xml` with `test-spring_jpa.xml`) does not import the production
  `spring_jpa.xml`, so the loader bean is not in H2 contexts at all.
- The Spring XML tests that parse or load the production XML still pass.
- To prove the loader itself is safe on H2, `shouldStartPassive_onH2WithoutArchiveTableOrMariaDbSql`
  runs the real loader on an in-memory H2:
  - without the archive table: no throw, `NO_RUN_RECORD`;
  - with a run row (so the MariaDB SQL runs on H2): no throw.

## Self-review

- **Every brief test is present with its exact values.**
- **Converter rule order is as written.** It is one short-circuit `||` in the brief's order,
  followed by the read.
- **`assign` decides NULL vs `''` only as written:** a null argument gives null and anything
  else gives `""`, in the both-empty branch and in the `EMPTY` branch. `unchanged` returns
  `current` itself.
- **SQL is parameterized.** Identifiers come only from `PhoneFields` and the schema's catalogue,
  backtick-quoted. Pattern, key and schema filter are bound parameters. The schema name in a
  `FROM` is quoted; it is the caller's argument, never request input.
- **The loader never fails start.** It catches `SQLException | RuntimeException` and the state
  stays passive.
- **No PHI is logged:** only the status, the count and the exception's simple class name. A
  test asserts the log line has no number.
- **State is reset in tests:** `@AfterEach` reset and `@ResourceLock` in both classes that set
  it.
- **Copyright header** copied from `PhoneNumber.java`; no `@author`. Javadoc on the public
  classes and the non-obvious methods. Tests carry `@Tag("unit")`, or
  `integration`/`flyway-schema` with the env condition. Names are `should<Action>_<context>`.
  Fixtures are 555-01XX or the brief's literals.

## Concerns (interpretations the brief did not settle)

1. **Extension fields have their own stored shape in the check.** `hPhoneExt`, `wPhoneExt` and
   `Contact.workPhoneExtension` are contact fields of kind EXTENSION. Their stored form is 1–10
   ASCII digits (spec "The stored form": `Extension field: <1-10 digits>`), not the `+…` number
   shape. Testing them against the number shape would count every extension (`22`), so a
   converted database could never become ACTIVE.
   - I test EXTENSION fields against `[0-9]{1,10}` (`PhoneNumber.STORED_EXTENSION_SHAPE`).
   - The MariaDB test asserts that `hPhoneExt = 22` is not counted.
   - The brief's wording, "not of the stored shape", does not say this.
2. **Line breaks in `unchanged`.** `PhoneNumberParser.fold` keeps CR and LF, because they are
   control characters that rule 1 does not fold. Fold alone would therefore fail the brief's
   `shouldKeepUnreadableText_whenBrowserChangedOnlyItsSpaces` (typed `"…(mom)\r\n"`).
   - The spec says the comparison tolerates a browser changing "spaces and line breaks".
   - `PhoneColumn` therefore turns each CR and LF into a space before `fold`, for this
     comparison only. Parser behaviour is unchanged.
3. **Bean location.** The `FlywaySchemaValidator` bean is in `spring_jpa.xml`, not
   `applicationContext.xml`. I put the loader right after it there, with `depends-on`, as the
   brief intends ("after the bean of FlywaySchemaValidator").
4. **Key matching is byte-exact (`CAST(key AS BINARY)`).** This mirrors how the entities decide
   (`PhoneFields.isContactKey`, Java `equals`). A `property` row named `FAXNUMBER` is therefore
   not counted, even though a collation-based JPA lookup would find it. The later conversion
   task should use the same predicate. The key column of each key/value table (`demographicExt`
   uses `key_val`, `property` uses `name`) is the one hand-listed map, in
   `PhoneStorageCheck.KEY_COLUMNS`, because `PhoneField` does not carry it. A unit test fails if
   a key/value contact table has no entry.

Other notes:
- `PhoneStorageCheck` compares the XML tag text and the list entries byte-exact, without trimming
  or unescaping, the same as the SQL side.
- The loader computes the count only when a run is on record. With `NO_RUN_RECORD`,
  `waitingCount()` is 0, not the number of legacy values.

---

## Fix round 1

Commit: `3df2b7f40 fix: anchor the stored-shape check at the absolute end; give extension columns their own converter`. It sits on top of the coordinator's `e2fd45523`. Not pushed; nothing amended or forced.

### What changed

1. **The end anchor.** Every pattern the SQL binds now goes through `PhoneStorageCheck.anchored(p)`, which gives `"^" + p + "\\z"`. In MariaDB's PCRE2, `\z` is the absolute end; `$` also matches before a final LF. This applies to the number shape, the extension shape and the blank test.
   - New MariaDB cases are counted: `+16045551234` followed by LF, and by CR, in `demographic.phone` and in a `demographicExt` `demo_cell` row. `22` followed by LF in an `hPhoneExt` row is counted too.
   - On the Java side, `matches()` already behaved this way. A unit test now pins it: `+16045551234\n` and `\r` are not stored, and `22\n` is not a stored extension.
2. **`StoredPhoneExtensionConverter`** is new, an `AttributeConverter<String,String>` annotated `@Converter`. Its rule, in this order:
   - null or `""` is returned as given;
   - a value of the stored extension shape is returned as given (`PhoneNumber.isStoredExtensionShape`, new and package-private, built from the shared `STORED_EXTENSION_SHAPE`);
   - a value holding `%` or `_` is returned as given;
   - when passive, the value is returned as given;
   - otherwise it is read with `readExtension(value, SETTER)`: a `NUMBER` gives its digits, anything else is returned as given.

   `convertToEntityAttribute` returns its argument. The Javadoc explains why the number converter must never sit on an extension column. `PhoneMappingPolicyUnitTest` now requires the converter by kind through `converterFor(kind)`: EXTENSION fields need `StoredPhoneExtensionConverter`, and every other kind needs `StoredPhoneNumberConverter`. No entity was changed; that is B9.
   - `StoredPhoneExtensionConverterUnitTest`, active:
     - `13101234`, `22` and `6045551234` are returned as the same reference;
     - `x22` and `ext. 22` give `22`;
     - `ext`, `22 (desk)` and `%22%` are returned as given.
   - Passive: everything passes through.
   - `PhoneStorageCheck` now tests extension values through `PhoneNumber.isStoredExtensionShape`, so the Java side has one definition.
3. **Skipped fields.** The `Check` seam in the loader now returns the whole `Result`.
   - The status is `ACTIVE` only when `total() == 0` and `skipped` is empty. Otherwise, with a run on record, it is `VALUES_WAITING`.
   - `waitingCount` is still the count of values; skipped fields are not values.
   - The log line is `Phone number storage: {status}, {n} values not in the stored form, {m} fields not checked`, with counts only.
   - New loader test `shouldWait_whenAFieldCouldNotBeChecked`: a run, total 0 and 2 skipped fields give `VALUES_WAITING`. The log says `2 fields not checked` and names no table or field.
   - New MariaDB test `shouldCheckEveryContactField_onTheFlywaySchema`: `skipped` is empty on the real context schema. It passes on ON and on BC; all 14 contact tables come from the common baseline.
4. **One definition of blank.** It is `PhoneStorageCheck.BLANK = [\t\n\x0B\f\r ]*`. Java compiles it, and the same string is bound anchored for SQL as `NOT (CAST(col AS BINARY) REGEXP ?)`, which replaces `TRIM(col) <> ''`.
   - This is the ASCII whitespace set rather than Java's full `isBlank()`. A byte-level SQL test cannot express Unicode whitespace exactly, so the two paths would otherwise disagree.
   - Unicode whitespace that `isBlank` accepts (for example U+3000) is therefore counted on both paths. That errs toward staying passive. The Javadoc says so.
   - A tab-only value is not counted, in the column test (`demographic.phone`) and in an `hPhoneExt` row.
5. **`runOnRecord` compares bytes.** It uses `CAST(kind AS BINARY) = CAST(? AS BINARY)`. The MariaDB test asserts that a `RUN` row is not a run record and that a `run` row is.

### Commands and output

Unit tests: the brief's command, plus the new converter test and the mapping policy test:
```
cd /home/user/carlos-release && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest='StoredPhoneNumberConverterUnitTest,StoredPhoneExtensionConverterUnitTest,PhoneColumnUnitTest,PhoneConversionStateLoaderUnitTest,Phone*UnitTest,PhoneMappingPolicyUnitTest'
Tests run: 74, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
(PhoneColumn 7, PhoneStorageCheck 5, PhoneNumber 11, boundary 1, field list 8, StoredPhoneNumberConverter 5, take-out 3,
 StoredPhoneExtensionConverter 4, PhoneConversionStateLoader 6, mapping policy 1, case file 2, raw reader policy 1,
 parser 13, PhoneFix 7)
```
Log: `/tmp/claude-0/s/554167326118/scratchpad/b8-fix1-unit.log`.

MariaDB 11.8.10 at 127.0.0.1:3311:
```
CARLOS_TEST_MARIADB_DAO=true CARLOS_TEST_MARIADB_URL='jdbc:mariadb://127.0.0.1:3311/' CARLOS_TEST_MARIADB_SCHEMA=flyway \
CARLOS_TEST_MARIADB_PROVINCE=<on|bc> CARLOS_TEST_MARIADB_USER=root CARLOS_TEST_MARIADB_PASSWORD= \
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -o test -Dtest=PhoneStorageCheckMariaDbIntegrationTest \
'-Dgroups=spring-context | mariadb-native' -Dtest.forkCount=1 [-Dcarlos.test.schema.expected=flyway  (ON)]
on: Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
bc: Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS
```
Logs: `b8-fix1-mariadb-on.log` and `b8-fix1-mariadb-bc.log`. No scratch schema was left on 3311.

Mutation check, ON: with the anchor put back to `$`, `shouldCountByBytes_notByCollation` fails. The check counted `demographic.phone` 3 instead of 4 and `demo_cell` 1 instead of 2, and missed `hPhoneExt` altogether. The file was then restored and checked identical with `cmp` (`b8-fix1-mutation.log`).

### Left as ruled
- `assign` keeps a `NUMBER` read with `leftoverDropped`.
- The extension shape still accepts telephone-shaped digits; that is for the conversion task.
- `PhoneMappingPolicyUnitTest`'s other per-column requirements (length ≥ 32, an `AsNumber()` accessor) still apply to the extension column. I changed only the converter requirement, as instructed. B9 may want to revisit `AsNumber` for an extension column.
