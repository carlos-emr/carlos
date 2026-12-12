/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static io.github.carlos_emr.carlos.temporal.TemporalConversionService.Mode.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.utility.ContentDigests;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;

/** Called by the native JDBC matrix, always inside its owned, empty database. */
public final class TemporalRehearsalProbe {
    private static final Path KIT = Path.of("docs/temporal/7177");
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private final String url;
    private final Properties login;
    private final String database;
    private final List<String> results = new ArrayList<>();
    private int lab = 97000;

    public TemporalRehearsalProbe(String server, String database, Properties login) {
        this.database = database;
        this.url = server + database + "?connectionCollation=utf8mb4_general_ci";
        this.login = login;
    }

    private Connection open() throws SQLException {
        var db = DriverManager.getConnection(url, login);
        try (var sql = db.createStatement()) {
            sql.execute("SET SESSION time_zone='+00:00',sql_mode='STRICT_ALL_TABLES,NO_ZERO_DATE'");
        }
        db.setAutoCommit(false);
        return db;
    }

    public void run(boolean bc, Path actual) throws Exception {
        var flyway = Flyway.configure().dataSource(url, login.getProperty("user"), login.getProperty("password"))
                .initSql("SET SESSION sql_mode='',collation_connection='utf8mb4_general_ci',innodb_strict_mode=0")
                .locations("classpath:db/migration/common", "classpath:db/migration/" + (bc ? "bc" : "on"))
                .failOnMissingLocations(true).ignoreMigrationPatterns(new String[0]).load();
        assertThat(flyway.migrate().migrationsExecuted).isPositive();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        var inputs = Files.readAllLines(KIT.resolve("cases.tsv"));
        results.add(inputs.getFirst() + "\traw_sha256\tstatus\tprecision\tsupplied_offset\tutc\tclinic_day");
        exercise(Optional.of(TORONTO), inputs.subList(1, inputs.size()));
        exercise(Optional.empty(), inputs.subList(1, inputs.size()));
        Files.write(actual, results);
        var oracle = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                KIT.resolve("TemporalReview.java").toString(), "--verify", actual.toString())
                .redirectErrorStream(true).start();
        String answer = new String(oracle.getInputStream().readAllBytes(), UTF_8);
        assertThat(oracle.waitFor()).as(answer).isZero();
        assertThat(results).hasSize(17);
    }

    private void exercise(Optional<ZoneId> sender, List<String> inputs) throws Exception {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        var generation = UUID.randomUUID();
        var settings = new TemporalRehearsal(database, generation, new byte[32], key,
                new ClinicZone(TORONTO), 1, sender, "native-probe", "1".repeat(40));
        try (var db = open()) {
            var service = new TemporalConversionService(db, settings);
            var dao = new TemporalPilotDao(db, settings);
            if (sender.isPresent()) {
                for (int i = 0; i < 17; i++) {
                    insert(dao, ++lab, 1, envelope(lab, 1, 1, 1, "20240823120000"), false);
                }
                db.commit();
                assertThat(service.execute(PROFILE).reports()).isEqualTo(17);
            }
            service.execute(INITIALIZE);
            assertThatThrownBy(() -> settings.requireVerifiedRun(db)).isInstanceOf(SQLException.class);
            db.rollback();
            if (sender.isPresent()) {
                dao.write(jdbc -> jdbc.prepareStatement("UPDATE hl7TextMessage SET message='?' WHERE lab_id=?"), lab);
                db.commit();
                assertThatThrownBy(() -> service.execute(APPLY)).isInstanceOf(SQLException.class);
                assertThat(dao.checkpoint("BUILDING")).isEqualTo(lab - 1);
                dao.write(jdbc -> jdbc.prepareStatement("UPDATE hl7TextMessage SET message=? WHERE lab_id=?"),
                        base64(envelope(lab, 1, 1, 1, "20240823120000")), lab);
                db.commit();
            }
            var converted = service.execute(APPLY);
            assertThat(service.execute(APPLY)).isEqualTo(converted);
            assertThat(service.execute(VERIFY)).isEqualTo(converted);
            settings.requireVerifiedRun(db);
            var differentKey = new TemporalRehearsal(database, generation, new byte[32], new byte[32],
                    new ClinicZone(TORONTO), 1, sender, "native-probe", "1".repeat(40));
            assertThatThrownBy(() -> differentKey.requireVerifiedRun(db)).isInstanceOf(SQLException.class);
            db.rollback();
            for (var line : inputs) {
                String[] fields = line.split("\t");
                if (!sender.map(ZoneId::getId).orElse("-").equals(fields[6])) continue;
                int patient = Integer.parseInt(fields[1].substring(1));
                var file = envelope(++lab, patient, Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), fields[5]);
                insert(dao, lab, patient, file, true);
                db.commit();
                assertThatThrownBy(() -> dao.claim(file, lab)).isInstanceOf(SQLException.class);
                db.rollback();
                try (var fresh = open()) {
                    var read = new TemporalPilotDao(fresh, settings);
                    var evidence = read.verify(read.source(lab));
                    var target = evidence.group().results().getLast();
                    String token = Optional.ofNullable(target.clock().raw()).orElse("-");
                    assertThat(token).isEqualTo(fields[5]);
                    assertThat(target.values()).containsExactly("9");
                    assertThat(read.observations(patient, Set.of(lab)).rows()).hasSize(evidence.group().results().size());
                    assertThat(read.observations(patient + 1, Set.of(lab)).rows()).isEmpty();
                    results.add(read.one(jdbc -> jdbc.prepareStatement("""
                            SELECT e.patient_no,e.obr_no,e.obx_no,LOWER(HEX(e.token_hash)),e.disposition,e.source_precision,
                              e.offset_seconds,e.occurred_utc,t.sender_zone
                            FROM lab_temporal_event e JOIN lab_temporal_report t
                              ON t.run_id=e.run_id AND t.lab_no=e.lab_no AND t.patient_no=e.patient_no
                            WHERE e.run_id=? AND e.lab_no=? AND e.event_role='OBSERVATION'
                            ORDER BY e.obr_no DESC,e.obx_no DESC LIMIT 1
                            """), r -> {
                        Integer offset = r.getObject(7, Integer.class);
                        var instant = Optional.ofNullable(r.getObject(8, LocalDateTime.class))
                                .map(time -> time.toInstant(ZoneOffset.UTC));
                        return String.join("\t", fields[0], "P" + r.getInt(1), r.getString(2), r.getString(3), Integer.toString(target.values().size()), token,
                                r.getString(9) == null ? "-" : r.getString(9), r.getString(4) == null ? "-" : r.getString(4),
                                r.getString(5), r.getString(6), offset == null ? "-" : offset == 0 ? "+00:00"
                                        : ZoneOffset.ofTotalSeconds(offset).getId(),
                                instant.map(Object::toString).orElse("-"),
                                instant.map(time -> time.atZone(TORONTO).toLocalDate().toString()).orElse("-"));
                    }, read.run, lab));
                    fresh.rollback();
                }
            }
            assertThat(service.execute(RECHECK).reports()).isEqualTo(lab - 97000);
            try (var independent = open()) {
                independent.setReadOnly(true);
                assertThat(new TemporalConversionService(independent, settings).execute(RECHECK).reports())
                        .isEqualTo(lab - 97000);
            }
            mutations(db, dao, service);
            if (sender.isEmpty()) {
                EpsilonApplicationProbe.prepare(dao);
                db.commit();
                EpsilonApplicationProbe.upload(database, generation, key);
                try (var fresh = open()) {
                    fresh.setReadOnly(true);
                    EpsilonApplicationProbe.verify(new TemporalPilotDao(fresh, settings));
                    assertThat(new TemporalConversionService(fresh, settings).execute(RECHECK).reports())
                            .isEqualTo(lab - 97000 + 2);
                }
            }
            service.execute(RETIRE);
            assertThatThrownBy(() -> settings.requireVerifiedRun(db)).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> dao.checkpoint("VERIFIED")).isInstanceOf(SQLException.class);
            db.rollback();
        }
    }

    private void mutations(Connection db, TemporalPilotDao dao, TemporalConversionService service) throws Exception {
        // A later invalid delivery must roll back everything including the file and patient route.
        var file = envelope(lab + 1, 1, 1, 1, "20250701120000-0400");
        insert(dao, lab + 1, 1, file, true);
        assertThatThrownBy(() -> dao.claim(file, lab + 1)).isInstanceOf(SQLException.class);
        db.rollback();
        assertThat(dao.tracked(lab + 1)).isFalse();
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE hl7TextMessage SET message='?' WHERE lab_id=97001"));
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE patientLabRouting SET demographic_no=3 WHERE lab_no=?"), lab);
        assertThat(dao.observations(2, Set.of(lab)).rows()).isEmpty();
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE lab_temporal_event SET occurred_utc=occurred_utc+INTERVAL 1 MICROSECOND"
                + " WHERE run_id=? AND lab_no=? AND event_role='OBSERVATION' ORDER BY obr_no DESC,obx_no DESC LIMIT 1"),
                dao.run, lab);
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE temporal_original SET sealed=REPEAT('x',OCTET_LENGTH(sealed)) WHERE run_id=? LIMIT 1"), dao.run);
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        dao.write(jdbc -> jdbc.prepareStatement("DELETE FROM lab_temporal_event WHERE run_id=? AND lab_no=? LIMIT 1"), dao.run, lab);
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO labMeasurementFilingQueue(lab_no,patient_no) VALUES(?,2)"), lab);
        assertThat(dao.capturedFor(lab, 2)).isTrue();
        assertThat(dao.capturedFor(lab, 1)).isFalse();
        long first = dao.enqueue(lab, 2);
        db.commit();
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE labMeasurementFilingQueue SET patient_no=1 WHERE lab_no=?"), lab);
        dao.enqueue(lab, 1);
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE labMeasurementFilingQueue SET patient_no=2 WHERE lab_no=?"), lab);
        long latest = dao.enqueue(lab, 2);
        db.commit();
        assertThat(dao.pending(lab, 2)).isEqualTo(latest).isGreaterThan(first);
        assertThatThrownBy(() -> dao.finish(first, "FILED")).isInstanceOf(SQLException.class);
        db.rollback();
        assertThatThrownBy(() -> service.execute(RETIRE)).isInstanceOf(SQLException.class);
        assertThat(dao.pending(lab, 2)).isEqualTo(latest);
        dao.write(jdbc -> jdbc.prepareStatement("DELETE FROM labMeasurementFilingQueue WHERE lab_no=?"), lab);
        dao.finish(latest, "HELD");
        db.commit();
        filingAndArchive(db, dao, service, file);
        assertThat(service.execute(RECHECK).reports()).isEqualTo(lab - 97000);
    }

    private void filingAndArchive(Connection db, TemporalPilotDao dao, TemporalConversionService service,
                                  EpsilonEnvelope file) throws Exception {
        int id = ++lab;
        insert(dao, id, 1, file, true);
        db.commit();
        long attempt = dao.immediate(id, 1);
        measurement(dao, id);
        dao.link(attempt, id, 1, id, 1, 1, 1);
        assertThatThrownBy(() -> dao.link(attempt, id, 1, id, 1, 1, 1)).isInstanceOf(SQLException.class);
        db.rollback();
        assertThat(dao.linked(id, id, 1)).isFalse();
        assertThat(dao.<Integer>one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM measurements WHERE id=?"), r -> r.getInt(1), id)).isZero();
        long retry = dao.immediate(id, 1);
        measurement(dao, id);
        dao.link(retry, id, 1, id, 1, 1, 1);
        dao.finish(retry, "FILED");
        db.commit();
        service.execute(RECHECK);
        assertThat(dao.observations(1, Set.of(id)).unambiguousLatest(true)).isPresent();
        readerControls(db, dao, id);
        service.execute(RECHECK);
        for (String change : List.of(
                "UPDATE measurements SET dataField='10' WHERE id=?",
                "UPDATE measurements SET demographicNo=2 WHERE id=?",
                "UPDATE measurementsExt SET val='0-1' WHERE measurement_id=? AND keyval='other_id'",
                "UPDATE lab_temporal_event SET occurred_utc=occurred_utc+INTERVAL 1 MICROSECOND"
                        + " WHERE lab_no=? AND event_role='OBSERVATION' AND run_id=?",
                "DELETE FROM lab_measurement_time WHERE measurement_id=? AND run_id=?",
                "DELETE FROM measurements WHERE id=?")) {
            if (change.endsWith("run_id=?")) dao.write(jdbc -> jdbc.prepareStatement(change), id, dao.run);
            else dao.write(jdbc -> jdbc.prepareStatement(change), id);
            assertThatThrownBy(() -> dao.observations(1, Set.of(id))).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        }
        long duplicate = dao.immediate(id, 1);
        measurement(dao, id + 100, id);
        dao.link(duplicate, id, 1, id + 100, 1, 1, 1);
        dao.finish(duplicate, "FILED");
        assertThatThrownBy(() -> dao.observations(1, Set.of(id))).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
        assertThat(dao.observations(1, Set.of(id)).unambiguousLatest(true)).isPresent();
        for (boolean commit : new boolean[]{false, true}) {
            dao.write(jdbc -> jdbc.prepareStatement("""
                    INSERT INTO measurementsDeleted(id,originalId,demographicNo,type,dataField,
                        measuringInstruction,dateObserved,dateEntered,dateDeleted)
                    SELECT id,id,demographicNo,type,dataField,measuringInstruction,dateObserved,dateEntered,CURRENT_TIMESTAMP
                    FROM measurements WHERE id=?
                    """), id);
            dao.archive(id, 1, id);
            dao.write(jdbc -> jdbc.prepareStatement("DELETE FROM measurements WHERE id=?"), id);
            if (commit) db.commit();
            else db.rollback();
            assertThat(dao.linked(id, id, 1)).isEqualTo(!commit);
            service.execute(RECHECK);
        }
        assertThat(dao.observations(1, Set.of(id)).rows()).isEmpty();
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE measurementsDeleted SET dateObserved='2024-04-01 10:00:00' WHERE id=?"), id);
        assertThatThrownBy(() -> service.execute(RECHECK)).isInstanceOf(SQLException.class);
    }

    /** Add synthetic neighbours in this transaction only, then restore the committed chart. */
    private static void readerControls(Connection db, TemporalPilotDao dao, int filed) throws Exception {
        int late = filed + 10;
        int unknown = filed + 11;
        int anotherPatient = filed + 12;
        int restricted = filed + 13;
        int newer = filed + 14;
        insert(dao, late, 1, envelope(late, 1, 1, 1, "20250630120000-0400"), true);
        insert(dao, unknown, 1, envelope(unknown, 1, 1, 1, "-"), true);
        insert(dao, anotherPatient, 2, envelope(anotherPatient, 2, 1, 1, "20250702120000-0400"), true);
        var privateBody = new String(envelope(restricted, 1, 1, 1, "20250703120000-0400").bytes(), UTF_8)
                .replace("|F|||", "|F||R|");
        var blocked = EpsilonEnvelope.parse(privateBody.getBytes(UTF_8));
        assertThat(blocked.fragments().getFirst().restricted()).isTrue();
        insert(dao, restricted, 1, blocked, true);
        insert(dao, newer, 1, envelope(newer, 1, 1, 1, "20250704120000-0400"), true);

        assertThat(dao.observations(1, Set.of()).rows()).isEmpty();
        assertThatThrownBy(() -> dao.observations(0, Set.of(filed))).isInstanceOf(SQLException.class);
        var oversized = java.util.stream.IntStream.rangeClosed(1, 257).boxed().collect(java.util.stream.Collectors.toSet());
        assertThatThrownBy(() -> dao.observations(1, oversized)).isInstanceOf(SQLException.class);
        var authorized = Set.of(unknown, late, anotherPatient, restricted, filed);
        var history = dao.observations(1, authorized);
        assertThat(history.rows()).extracting(TemporalObservationHistory.Observation::lab)
                .containsExactly(filed, late, unknown);
        assertThat(history.latestKnown()).extracting(TemporalObservationHistory.Observation::lab).containsExactly(filed);
        assertThat(history.unambiguousLatest(true)).isEmpty();
        assertThat(history.rows().getFirst().display(TORONTO)).isEqualTo("2025-07-01T12:00:00-04:00");
        assertThat(history.rows().getLast().instant()).isEmpty();
        var graph = history.graph(io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange.parse(
                "2025-07-01", "2025-07-01", TORONTO));
        assertThat(graph.plotted()).extracting(TemporalObservationHistory.Observation::lab).containsExactly(filed);
        assertThat(graph.held()).isEqualTo(2);
        assertThat(dao.observations(2, authorized).rows()).extracting(TemporalObservationHistory.Observation::lab)
                .containsExactly(anotherPatient);
        var mixed = dao.observations(1, Set.of(newer, filed));
        assertThat(mixed.rows()).extracting(TemporalObservationHistory.Observation::lab).containsExactly(newer, filed);
        assertThat(mixed.latestKnown()).extracting(TemporalObservationHistory.Observation::lab).containsExactly(filed);
        assertThat(mixed.unambiguousLatest(true)).isEmpty();

        // A duplicate routing must not multiply an observation or confer access.
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO patientLabRouting(lab_no,lab_type,demographic_no,created)"
                + " VALUES(?,'HL7',2,CURRENT_TIMESTAMP)"), late);
        assertThat(dao.observations(1, Set.of(late)).rows()).isEmpty();
        assertThat(dao.observations(2, Set.of(late)).rows()).isEmpty();
        // The structured CDS source owns this clock even for a caller authorized on both sides.
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO cds_laboratory_result(id,demographicNo,runId,sourcePath,laboratoryName,abnormalFlag,
                    collectionPrecision,requisitionPrecision,nativeLabNo,importedBy)
                VALUES(REPEAT('a',64),1,?,'/synthetic','synthetic','N','DAY','DAY',?,'test')
                """), UUID.randomUUID().toString(), filed);
        assertThat(dao.observations(1, Set.of(filed)).rows()).isEmpty();
        db.rollback();
        assertThat(dao.observations(1, authorized).rows()).extracting(TemporalObservationHistory.Observation::lab)
                .containsExactly(filed);
    }

    private static void measurement(TemporalPilotDao dao, int id) throws SQLException {
        measurement(dao, id, id);
    }

    private static void measurement(TemporalPilotDao dao, int id, int report) throws SQLException {
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO measurements(id,demographicNo,type,dataField,measuringInstruction,dateObserved,dateEntered)
                VALUES(?,1,'TEST','9','test','2025-07-01 12:00:00',CURRENT_TIMESTAMP)
                """), id);
        for (var item : java.util.Map.of("lab_no", String.valueOf(report), "identifier", "TEST", "other_id", "0-0").entrySet()) {
            dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementsExt(measurement_id,keyval,val) VALUES(?,?,?)"),
                    id, item.getKey(), item.getValue());
        }
    }

    private static EpsilonEnvelope envelope(int id, int patient, int order, int obx, String raw) throws Exception {
        var body = new StringBuilder("MSH|^~\\&|SYNTHETIC||||20240102120000-0500||ORU^R01|")
                .append(id).append("|P|2.3\rPID|1||").append(patient).append("\r");
        for (int i = 1; i <= order; i++) {
            body.append("OBR|").append(i).append("|||||20240102120000-0500\r");
            for (int j = 1; j <= (i == order ? obx : 1); j++) {
                String value = i == order && j == obx ? raw : "20240701120000-0400";
                body.append("OBX|").append(j).append("|NM|TEST^Demo||9|mg|||||F");
                if (!value.equals("-")) body.append("|||").append(value);
                body.append("\r");
            }
        }
        byte[] bytes = body.toString().getBytes(UTF_8);
        return EpsilonEnvelope.read(new ByteArrayInputStream(bytes), bytes.length);
    }

    private static String base64(EpsilonEnvelope file) {
        return Base64.getEncoder().encodeToString(file.fragments().getFirst().body().getBytes(UTF_8));
    }

    private static void insert(TemporalPilotDao dao, int id, int patient, EpsilonEnvelope file, boolean claim)
            throws Exception {
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO fileUploadCheck(id,md5sum,date_time) VALUES(?,?,CURRENT_TIMESTAMP)"),
                id, ContentDigests.md5Hex(new ByteArrayInputStream(file.bytes())));
        if (claim) {
            io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.EpsilonHandler.checkedParser(file.fragments().getFirst());
            dao.claim(file, id);
        }
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO hl7TextMessage(lab_id,fileUploadCheck_id,message,type,serviceName,created)"
                + " VALUES(?,?,?,'EPSILON','test',CURRENT_TIMESTAMP)"), id, id, base64(file));
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO hl7TextInfo(lab_no,report_status) VALUES(?,'F')"), id);
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO patientLabRouting(lab_no,lab_type,demographic_no,created)"
                + " VALUES(?,'HL7',?,CURRENT_TIMESTAMP)"), id, patient);
        if (claim) dao.capture(dao.source(id), file, file.fragments().getFirst());
    }
}
