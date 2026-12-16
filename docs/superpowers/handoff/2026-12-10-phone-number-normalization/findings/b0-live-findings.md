# Task B0 — live findings (Steps 1, 2, 4)

Date: 2026-12-10. Server: MariaDB 11.8.10 (throwaway, `127.0.0.1:3311`). JDK: OpenJDK 25.0.5
(`/usr/lib/jvm/java-25-openjdk-amd64`), installed here with `apt-get install -y openjdk-25-jdk-headless`
because the container had only JDK 21 and the release compiles with `<release>25</release>`
(carlos-ctl also insists on Java 25). Release tree: `/home/user/carlos-release` at `998bbf0d5`
(`git status` clean before and after; only `target/` written). Versions from its `pom.xml`:
Hibernate `7.4.14.Final` (dependencyManagement), Flyway `13.12.0` (`flyway.version`),
`mariadb-java-client` `3.5.11`. All spike files are under
`/tmp/claude-0/s/554167326118/scratchpad/b0/`. Only fictional 555-01XX numbers were used.
Spike databases `b0_conv_1a`, `b0_widen_1c`, `b0_flyway_1b` and user `b0_carlos` were dropped
afterwards, and the server's global `sql_mode` / `innodb_strict_mode` / `general_log` were restored
(`log_output` set back to `FILE`, the server default; its prior value was not recorded).

---

## 1a. AttributeConverter on a String column (Hibernate 7.4.14.Final, MariaDB 11.8.10)

**Setup.** `b0/conv/` (pom: hibernate-core 7.4.14.Final, mariadb-java-client 3.5.11, slf4j-simple).
Entity `Contact` with `@Convert(converter = ProbeConverter.class) @Column(name="phone", length=32) String phone`
on table `b0_contact (phone varchar(32) DEFAULT NULL) ... CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci`.
Dialect reported: `org.hibernate.dialect.MariaDBDialect, version: 11.8.10`.
URL: `jdbc:mariadb://127.0.0.1:3311/b0_conv_1a?useSSL=false&characterEncoding=UTF-8&connectionCollation=utf8mb4_general_ci&jdbcCompliantTruncation=false`.
What reached the database was recorded three ways: the converter prints every call, Hibernate
`org.hibernate.orm.jdbc.bind` at TRACE logs each bound value, and the server's `general_log`
(`log_output=TABLE`) shows each statement as received (the driver interpolates client-side).

Two converter modes, same queries:
- `probe`: rewrites **any** value not starting with `+` to `+1`+digits — shows whether Hibernate calls the converter at all.
- `spec`: converts only a value that is a whole 10-digit number with separators `0-9 ().-/` and nothing dropped; anything else passes unchanged (the spec's rule: "anything else is written exactly as given").

Commands:
```
cd b0/conv && JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -B -q -ntp compile dependency:build-classpath -Dmdep.outputFile=cp.txt
java -Dprobe.mode={probe|spec} -Dorg.jboss.logging.provider=slf4j -Dorg.slf4j.simpleLogger.log.org.hibernate.SQL=debug \
     -Dorg.slf4j.simpleLogger.log.org.hibernate.orm.jdbc.bind=trace -cp target/classes:$(cat cp.txt) spike.Main "<url above>"
mariadb -e "SELECT argument FROM mysql.general_log WHERE argument LIKE '%b0_contact%'"
```
Logs: `b0/conv/1a-run-probe.log`, `1a-run-spec.log`, `1a-general-log-probe.txt`, `1a-general-log-spec.txt`.

Results (server-received text from `general_log`; identical in both modes unless noted):

| Case | Converter called? | What reached MariaDB | Rows |
|---|---|---|---|
| persist `604-555-0101` | yes | `insert ... values ('+16045550101')` | column `+16045550101` |
| `where c.phone = :p`, `(604) 555-0101` | yes | `where c1_0.phone='+16045550101'` (bound `+16045550101`) | 1 |
| HQL literal `where c.phone = '604 555 0101'` | yes | SQL rendered with the literal already converted: `where c1_0.phone='+16045550101'` | 1 |
| literal on the left, `'604 555 0101' = c.phone` | yes | `where '+16045550101'=c1_0.phone` | 1 |
| `in (:a, :b)` | yes, per element | `in ('+16045550101','+16045550199')` | 1 |
| bulk `update ... set c.phone = :p where c.phone = :old` (`604.555.0102`, `604-555-0101`) | yes, both | `update b0_contact c1_0 set phone='+16045550102' where c1_0.phone='+16045550101'` | 1 updated |
| bulk literals `set c.phone = '604 555 0103' where c.phone = '(604) 555-0102'` | yes, both | `set phone='+16045550103' where c1_0.phone='+16045550102'` | 1 updated |
| Criteria `cb.equal(phone, '604/555/0104')` | yes | bound `+16045550104` | — |
| `like :p`, `%604-555%` | **yes** | probe: `like replace('+1604555',...)`; spec: `like replace('%604-555%',...)` | 0 (both) |
| `like :p`, `%604555%` | **yes** | probe: `'+1604555'` (0 rows); spec: `'%604555%'` (**1 row**) | |
| HQL literal `like '%604-555%'` | **yes** | probe: `like '+1604555'`; spec: `like '%604-555%'` | 0 |
| Criteria `cb.like(phone, '%604-555%')` | **yes** | probe: bound `+1604555`; spec: bound `%604-555%` | 0 |
| bulk `update ... where c.phone like :q`, `%5550103` | **yes** | probe: `'+15550103'` (0 updated); spec: `'%5550103'` (1 updated) | |
| `like :p` with a whole number, no wildcard, `604-555-0103` | **yes** | **both modes** bound `+16045550103` (converted) | |

Excerpt (spec mode):
```
=== F HQL 'where c.phone like :p', p='%604-555%'
  [converter toDb] '%604-555%' -> '%604-555%'
DEBUG org.hibernate.orm.jdbc.bind - binding parameter (1:VARCHAR) <- [%604-555%]
  matched rows: 0
=== G HQL 'where c.phone like :p', p='%604555%'
  [converter toDb] '%604555%' -> '%604555%'
  matched rows: 1
=== L HQL 'where c.phone like :p', p='604-555-0103' (a whole number, no wildcard)
  [converter toDb] '604-555-0103' -> '+16045550103'
DEBUG org.hibernate.orm.jdbc.bind - binding parameter (1:VARCHAR) <- [+16045550103]
```
Excerpt (probe mode): `[converter toDb] '%604-555%' -> '+1604555'` then
`select ... where c1_0.phone like replace('+1604555','\\','\\\\')`.

**Verdict: as the spec reports for every row it lists** (`:p`, literals and bulk `set`/`where` are
normalised; `like '%604-555%'` does not match, `like '%604555%'` matches). **But the brief's wording
"and not `LIKE` patterns" is not what Hibernate does:** Hibernate 7.4.14 passes every `LIKE` pattern
— named parameter, HQL literal and Criteria — through the attribute's converter. The spec's `LIKE`
results hold only because its converter leaves a pattern it cannot read as a whole number
unchanged. Consequence for the builder: `StoredPhoneNumberConverter` must return any value that
contains `%` or `_` (or anything else it would have to drop) exactly as given, and Task tests should
pin "a `LIKE` pattern reaches the database unchanged" (e.g. `%6045550101%`); a `LIKE` operand that is
a whole number with no wildcard is converted (harmless: it then equals the stored form).

---

## 1b. Java migration in `db.migration.common` through the release FlywayRunner (Flyway 13.12.0)

**How it was run (no substitution of the runner).**
1. Built the release WAR (Step 4's `mvn package -Pjspc -DskipTests=true`) → `target/carlos-2026.08.0-beta11-SNAPSHOT.war`.
2. Built the launcher with the release's own script, from the release root:
   `env -u JAVA_TOOL_OPTIONS -u _JAVA_OPTIONS JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 sh debian/build-flyway-runner.sh target/carlos-2026.08.0-beta11-SNAPSHOT.war b0/runner`
   → `PASS Flyway existing-object notes...`, `PASS Flyway MariaDB driver, legacy URL compatibility and TLS policy`,
   `built b0/runner/carlos-flyway-runner.jar`. (With this container's `JAVA_TOOL_OPTIONS` set, the
   script's `FlywayRunnerJdbcTest` fails — `invalid URL must produce one sanitized error line` — because
   the child JVM prints the `Picked up JAVA_TOOL_OPTIONS` banner on stderr; an environment artifact, not a release defect.)
3. Webapp: `b0/webapp/WEB-INF/classes` = copy of the exploded WAR's `WEB-INF/classes`; `WEB-INF/lib` →
   symlink to the exploded WAR's `WEB-INF/lib` (flyway-core-13.12.0, flyway-mysql-13.12.0, mariadb-java-client-3.5.11).
   **The only addition** to `WEB-INF/classes/db/migration/common/`: spike `V1.0.59.71__b0_spike_prepare.sql`
   (creates `b0_spike_order`, `b0_phone_spike` with 4 rows `604-555-0111..0114`, `b0_phone_archive`),
   `V1_0_59_72__Convert_phone_numbers.class` (package `db.migration.common`, extends `BaseJavaMigration`,
   compiled `--release 25` against the WAR's flyway-core; logs env + session settings, then for each row
   archives the original and rewrites it; with `CARLOS_B0_FAIL=1` it throws after two rows) and
   `V1.0.59.73__b0_spike_after.sql`. Sources: `b0/mig/`.
4. Launcher `b0/run-runner.sh` = carlos-ctl `run_flyway()`:
   `java -cp "runner/carlos-flyway-runner.jar:webapp/WEB-INF/classes:webapp/WEB-INF/lib/*" io.github.carlos_emr.carlos.deb.FlywayRunner <cmd> classpath:db/migration/common,classpath:db/migration/on`
   with `FLYWAY_URL=jdbc:mysql://127.0.0.1:3311/b0_flyway_1b?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&connectionCollation=utf8mb4_general_ci`
   (carlos-ctl `java_env()` form), `FLYWAY_USER=b0_carlos` (non-SUPER, `ALL ON b0_flyway_1b.*`), `FLYWAY_PASSWORD`.
   Server set like the packaged drop-in for the run: `SET GLOBAL sql_mode=''; SET GLOBAL innodb_strict_mode=0`.
   Database created empty (`utf8mb4_general_ci`); the run applies the full ON genesis and every release migration.

**Run 1** `CARLOS_B0_SPIKE_ENV=set-by-launcher-42 CARLOS_B0_FAIL=1 ./run-runner.sh migrate` → rc=1, 11 s:
```
[B0 java migration] CARLOS_B0_SPIKE_ENV=set-by-launcher-42 CARLOS_B0_FAIL=true
[B0 java migration] @@SESSION.sql_mode='IGNORE_SPACE,STRICT_TRANS_TABLES' autocommit=0 isolation=REPEATABLE-READ collation_connection=utf8mb4_general_ci jdbc autoCommit=false
[B0 java migration] failing on purpose after 2 rows
ERROR ... Migration of schema `b0_flyway_1b` to version "1.0.59.72 - Convert phone numbers" failed! ...
flyway migrate failed: Migration failed !
```
After it: history rank 107 `1.0.59.71 SQL success=1`, rank 108 `1.0.59.72 | Convert phone numbers | JDBC |
script db.migration.common.V1_0_59_72__Convert_phone_numbers | checksum NULL | success=0`; `1.0.59.73` not run.
`b0_phone_spike` still `604-555-0111..0114` (two rewrites rolled back), `b0_phone_archive` 0 rows (two archive
inserts rolled back), `b0_spike_order` holds only `V1.0.59.71 sql` (the migration's own insert rolled back).

**Run 2** `migrate` again, not repaired → rc=1:
`Validate failed: Migrations have failed validation / Detected failed migration to version 1.0.59.72 (Convert phone numbers). / Please remove any half-completed changes then run repair`.
`info` → `1.0.59.71 Success`, `1.0.59.72 Failed ... JDBC`, `1.0.59.73 Pending ... SQL`.

**Run 3** `./run-runner.sh repair` → rc=0, `repaired flyway_schema_history`.

**Run 4** `CARLOS_B0_SPIKE_ENV=set-by-launcher-44 ./run-runner.sh migrate` → rc=0:
`[B0 java migration] converted 4 rows` / `applied 2 migration(s); schema is at 1.0.59.73`.
History: rank 107 `1.0.59.71 SQL 1`, 108 `1.0.59.72 JDBC 1`, 109 `1.0.59.73 SQL 1`. `b0_spike_order`:
`1 V1.0.59.71 sql`, `3 V1.0.59.72 java env=set-by-launcher-44 sql_mode=IGNORE_SPACE,STRICT_TRANS_TABLES`,
`4 V1.0.59.73 sql` (seq 2 = the rolled-back insert of run 1). Rows `+16045550111..0114`, archive holds the 4 originals.

**Run 5/6** `validate` from a fresh JVM → `schema validates against the migrations shipped in this WAR`;
`migrate` again → `applied 0 migration(s); schema is at (unchanged)` (the Java migration did not run again).

Logs: `b0/1b-run1-migrate-fail.log`, `1b-run2-migrate-unrepaired.log`, `1b-run2b-info.log`,
`1b-run3-repair.log`, `1b-run4-migrate.log`, `1b-run5-validate.log`, `1b-run6-migrate-again.log`.

**Verdict: as the spec reports** — found through `classpath:db/migration/common` (type `JDBC`), ran between
`V1.0.59.71` and `V1.0.59.73` in version order, a failure part way rolled back its own InnoDB DML and was recorded
`success=0`, migrate was refused until `FlywayRunner repair`, then `migrate` completed it, validated from a fresh
instance and did not run again. Additionally: the full ON genesis plus all release migrations apply on 11.8.10 through the runner.

---

## 1c. `ALTER TABLE … MODIFY … varchar(32), ALGORITHM=INSTANT` on InnoDB (MariaDB 11.8.10)

Release schema for such columns (`V1__baseline_schema.sql`): `demographic.phone varchar(20) DEFAULT NULL`,
table `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci`; row format `Dynamic` (server default).
There is no indexed or `NOT NULL DEFAULT ''` `varchar(20)` number column in the release schema (the real ones
are `billing_on_3rdPartyAddress.telephone/fax varchar(15) NOT NULL DEFAULT ''` and indexed `faxes.faxline varchar(11)`),
so synthetic `varchar(20)` tables with the same charset/collation were used, and the real columns were also widened.

Commands: `mariadb -v -v --table --force < b0/widen/1c.sql` (synthetic, db `b0_widen_1c`) and
`< b0/widen/1c-genesis.sql` (real tables created by the runner in `b0_flyway_1b`). Output: `b0/widen/1c.out`, `1c-genesis.out`.

| Column | Statement | Result |
|---|---|---|
| nullable `phone varchar(20) DEFAULT NULL` | `MODIFY phone varchar(32) DEFAULT NULL, ALGORITHM=INSTANT` | `Query OK, 0 rows affected` |
| `telephone varchar(20) NOT NULL DEFAULT ''` | `MODIFY telephone varchar(32) NOT NULL DEFAULT '', ALGORITHM=INSTANT` | OK |
| indexed `faxline varchar(20) DEFAULT NULL, KEY faxline` | `MODIFY faxline varchar(32) DEFAULT NULL, ALGORITHM=INSTANT` | OK |
| two `varchar(15) NOT NULL DEFAULT ''` | both to `varchar(32)` in one ALTER, INSTANT | OK |
| nullable and indexed, further to `varchar(40)` | INSTANT | OK |
| real `demographic.phone`, `phone2` (varchar(20)) | to `varchar(32)`, INSTANT | OK |
| real `billing_on_3rdPartyAddress.telephone`, `fax` (varchar(15) NOT NULL DEFAULT '') | to `varchar(32)`, INSTANT | OK |
| real indexed `faxes.faxline` (varchar(11)) | to `varchar(32)`, INSTANT | OK |
| control: `varchar(32)` → `varchar(64)` (crosses 255 bytes in utf8mb4) | INSTANT | `ERROR 1846 (0A000): ALGORITHM=INSTANT is not supported. Reason: Cannot change column type. Try ALGORITHM=COPY` |

Rows, NULLs and `''` unchanged afterwards; `CHECK TABLE` OK on all four synthetic tables. The control shows INSTANT
does refuse when a rebuild would be needed, so the passes are meaningful. Same run, packaged `sql_mode=''`:
`INSERT ... ('604-555-0106 ext 12345')` (22 chars) into `varchar(20)` → `Warning 1265 Data truncated`, stored
`604-555-0106 ext 123` (20 chars) — the problem the widening solves, as the spec says.

**Verdict: as the spec reports** (all INSTANT widenings to 32, and to 40, succeed on 11.8.10).

---

## 2. Environment variable and `sql_mode` in the FlywayRunner JVM

- **Env var:** the Java migration called `System.getenv("CARLOS_B0_SPIKE_ENV")`, set only in the launcher's
  environment (as carlos-ctl `run_flyway(command, extra_env)` merges `extra_env` into `os.environ` before `run()`),
  and got it: run 1 `set-by-launcher-42`, run 4 `set-by-launcher-44` (also written to `b0_spike_order` by the migration).
  `CARLOS_B0_FAIL` steered the failure the same way.
- **`sql_mode` of the migration's own connection** (`context.getConnection()`, runner URL without
  `jdbcCompliantTruncation`, server global `sql_mode=''` as packaged): `IGNORE_SPACE,STRICT_TRANS_TABLES`
  (`autocommit=0`, `REPEATABLE-READ`, `collation_connection=utf8mb4_general_ci`).
  Cross-check with a one-off JDBC probe (`b0/sqlmode/SqlMode.java`, WAR classpath, user `b0_carlos`):

  | URL | global `''` (packaged) | global = 11.8 default `STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_AUTO_CREATE_USER,NO_ENGINE_SUBSTITUTION` |
  |---|---|---|
  | runner URL via `MariaDbCompatibilityDriver` | `IGNORE_SPACE,STRICT_TRANS_TABLES` | `IGNORE_SPACE,` + the global |
  | plain `jdbc:mariadb:` same options | `IGNORE_SPACE,STRICT_TRANS_TABLES` | `IGNORE_SPACE,` + the global |
  | runner URL + `&jdbcCompliantTruncation=false` | `IGNORE_SPACE` | `IGNORE_SPACE,` + the global |

  So the driver (Connector/J 3.5.11 default `jdbcCompliantTruncation=true`) adds `STRICT_TRANS_TABLES` and
  `IGNORE_SPACE` to the session. In the migration a too-long write is **refused**, not truncated: with that
  session mode, `UPDATE billing_on_3rdPartyAddress SET telephone = '<33 chars>'` on `varchar(32)` →
  `ERROR 1406 (22001): Data too long for column 'telephone'`, row unchanged. (The application's own URL
  passes `jdbcCompliantTruncation=false` per the spec, so the app session differs from the migration session.)

**Verdict: as expected** — env var visible to the Java migration; migration session `sql_mode` =
`IGNORE_SPACE,STRICT_TRANS_TABLES` on a packaged (`sql_mode=''`) server.

---

## 4. `jspc` profile on the untouched release tree

Profile `jspc` (`pom.xml` ~L2693): `io.leonard.maven.plugins:jspc-maven-plugin:5.0.0` with
`tomcat-jasper ${tomcat.version}` (11.0.29), executions `jspc` (all `*.jsp`, excluding `*.jspf`,
`attachConsultation2.jsp`, `PMmodule/Admin/Bed/Bed.jsp`, `PMmodule/Admin/AgencyEdit/bed.jsp`) and
`jspc-dispatched-fragments` (8 listed `.jspf`); dependency-lock check skipped. CI (`maven-project.yml` job `jspc`)
and the devcontainer run it as `make jspc` = `mvn package -Pjspc -DskipTests=true`.

Command (from `/home/user/carlos-release`, JDK 25):
```
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn -B -ntp package -Pjspc -DskipTests=true
```
- Cold-ish run (local repo started at 64 MB, dependencies downloaded through the proxy): **BUILD SUCCESS,
  `Total time: 06:40 min`** (wall 403 s, 16:26:36Z–16:33:19Z). Log `b0/jspc.log`.
  `jspc`: `Number total of jsps : 1001`, `Compilation completed in 0 min, 35 sec`;
  `jspc-dispatched-fragments`: `Number total of jsps : 8`, `0 min, 0 sec`. Also compiled 5514 main and
  3629 test sources, ran javadoc, and built `target/carlos-2026.08.0-beta11-SNAPSHOT.war`.
  Generated: 1006 classes under `target/jspc/classes`, 8 under `target/jspc-fragments/classes`.
- Warm offline rerun over the same `target/` (`mvn -B -ntp -o package -Pjspc -DskipTests=true`): `-o` works
  (nothing unreachable needed); **BUILD SUCCESS, `Total time: 04:45 min`** (wall 287 s). Log `b0/jspc-warm.log`.
  Note: both jspc executions then reported `Number total of jsps : 1001` / `8` but
  `Compilation completed in 0 min, 0 sec` — the plugin skips JSPs whose generated classes in `target/jspc*`
  are up to date. A later task that wants every JSP re-translated (B9–B20) should delete
  `target/jspc` and `target/jspc-fragments` first (or run `mvn clean package -Pjspc -DskipTests=true`); an
  edited JSP is newer than its class and is translated again either way.

**Verdict:** the profile passes on the untouched release branch: `mvn -B -ntp package -Pjspc -DskipTests=true`
(= `make jspc`), 6 min 40 s from a mostly cold local repository, 4 min 45 s warm/offline on 4 cores; the
JSP translation itself is ~35 s of that.
