# Independent check of Hibernate timestamp storage

**Result.** In the two Toronto sessions tested, an application round trip concealed a five-hour error in a deliberately tested `Instant` to `TIMESTAMP(6)` mapping. The proposed UTC `DATETIME(6)` mapping passed the same check. Test both readings for every new mapping.

These are synthetic observations using the CARLOS driver and dialect in isolation. There is no finding here that existing clinic data has this shift. A full packaged CARLOS run remains a release requirement.

## Observed values

All values below are UTC on 2 November 2025. Both input times correspond to Toronto 01:30, at different offsets. The results were identical on MariaDB 11.4.14 and 11.8.8.

| ID | Supplied instant | Hibernate reread of both Instant fields | Separate UTC read of DATETIME(6) | Separate UTC read of TIMESTAMP(6) |
| --- | --- | --- | --- | --- |
| 1 | 05:30:00.123456 | 05:30:00.123456 | 05:30:00.123456 | 10:30:00.123456 |
| 2 | 06:30:00.123456 | 06:30:00.123456 | 06:30:00.123456 | 11:30:00.123456 |

The separate offset mapping returned 01:30:00.123456 at −04:00 and −05:00 respectively, storing −14400 and −18000 seconds. A separate legacy `java.util.Date` to `TIMESTAMP(6)` control stored both at 05:30:00.123000 UTC. Precision already fell to milliseconds in the legacy Java type.

## How to repeat the experiment

Use a disposable synthetic database. The kit’s Python script exercises a different question, the sensitivity of keyed snapshots to corruption. It does not run Hibernate.

1. Use CARLOS [489299eb](https://github.com/carlos-emr/carlos/tree/489299ebf2ff31208d093583673bc5fb3b12df7f), its `MariaDbCompatibilityDriver` and `OscarMySQL5Dialect`, JDK 25, Hibernate 7.4.14.Final and MariaDB Connector/J 3.5.11. Run with 32 KiB InnoDB pages and populated time zone tables.
2. Set the JVM to `America/Toronto`. Use a connection supplied to Hibernate with `connectionTimeZone=America/Toronto` and execute `SET SESSION time_zone='America/Toronto'` on that connection. The test also used `zeroDateTimeBehavior=round`, `useOldAliasMetadataBehavior=true`, `jdbcCompliantTruncation=false`, `characterEncoding=UTF-8` and `connectionCollation=utf8mb4_general_ci`. It disabled Hibernate boot metadata access and did not override Hibernate’s JDBC time zone. Record the exact runtime configuration when repeating the test.
3. In an isolated schema create a regular InnoDB table with integer primary key `id`, `inst DATETIME(6)` and `timestamp_inst TIMESTAMP(6) NULL`. Use default Hibernate `Instant` fields for both. For the offset and legacy controls, use `odt DATETIME(6)`, `offsetSeconds INT` and `legacy TIMESTAMP(6) NULL`. Map `odt` as `OffsetDateTime` with `@TimeZoneStorage(TimeZoneStorageType.COLUMN)` and `@TimeZoneColumn(name="offsetSeconds")`. Set the legacy field with `Date.from(input)`.
4. For each keyed instant above, persist exactly the same input through both Instant fields. Commit, close the Hibernate session and reload in a new session using the same configured JDBC connection. Record the application-visible values before doing the independent comparison.
5. Open a second database connection and run the following read against the disposable table. Compare each column with the keyed expected value above, including the fractional digits. Verify the session returned `+00:00`. A difference of zero between columns alone cannot establish correctness.

```sql
SET SESSION time_zone = '+00:00';
SELECT @@session.time_zone, VERSION();
SELECT id, inst, timestamp_inst, legacy, odt, offsetSeconds,
       TIMESTAMPDIFF(MINUTE, inst, timestamp_inst) AS drift_min
FROM ormcheck
ORDER BY id;
```

For release qualification, repeat through the packaged application and a newly borrowed connection, both prepared-statement paths and every supported session profile. Include a summer instant, leap day, spring gap, both sides of local midnight and pre-1970 values where the target supports them. A changed driver may fix the negative control. Preserve the invariant that the approved target must match the supplied instant in both the independent SQL read and the application read.
