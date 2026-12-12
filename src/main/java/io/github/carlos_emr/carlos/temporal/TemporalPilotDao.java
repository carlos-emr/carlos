/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static io.github.carlos_emr.carlos.temporal.TemporalRehearsal.hash;
import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope.Clock;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope.Fragment;
import io.github.carlos_emr.carlos.utility.ContentDigests;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Restricted, connection-scoped store. The borrowing service owns the transaction.
 * No cascades or changes to old lab columns. All read paths recheck the source
 * rather than interpreting a missing association as an ordinary legacy result.
 */
public final class TemporalPilotDao {
    private final Connection db;
    final TemporalRehearsal settings;
    final byte[] run;

    public TemporalPilotDao(Connection db, TemporalRehearsal settings) throws SQLException {
        settings.requireDatabase(db);
        require(!db.getAutoCommit());
        this.db = db;
        this.settings = settings;
        this.run = settings.generation();
    }

    static void require(boolean condition) throws SQLException {
        if (!condition) throw new SQLException("Inconsistent EPSILON rehearsal evidence");
    }

    private static void bind(PreparedStatement statement, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            Object value = values[i];
            if (value instanceof byte[] data) statement.setBytes(i + 1, data);
            else statement.setObject(i + 1, value);
        }
    }

    /** Each call site prepares fixed SQL. Only JDBC bind values come from a report or request. */
    @FunctionalInterface interface Query { PreparedStatement prepare(Connection connection) throws SQLException; }

    @FunctionalInterface interface Mapper<T> { T read(ResultSet row) throws SQLException; }

    <T> List<T> rows(Query query, Mapper<T> mapper, Object... values) throws SQLException {
        return rows(0, query, mapper, values);
    }

    private <T> List<T> rows(int fetchSize, Query query, Mapper<T> mapper, Object... values) throws SQLException {
        List<T> output = new ArrayList<>();
        try (var statement = query.prepare(db)) {
            statement.setQueryTimeout(30);
            if (fetchSize > 0) statement.setFetchSize(fetchSize);
            bind(statement, values);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    output.add(mapper.read(result));
                    require(result.getWarnings() == null);
                }
                require(statement.getWarnings() == null);
            }
        }
        return output;
    }

    <T> T one(Query query, Mapper<T> mapper, Object... values) throws SQLException {
        List<T> result = rows(query, mapper, values);
        require(result.size() == 1);
        return result.getFirst();
    }

    void write(Query query, Object... values) throws SQLException {
        try (var statement = query.prepare(db)) {
            statement.setQueryTimeout(30);
            bind(statement, values);
            require(statement.executeUpdate() == 1 && statement.getWarnings() == null);
        }
    }

    public void begin() throws SQLException {
        write(jdbc -> jdbc.prepareStatement("INSERT INTO temporal_run(run_id,snapshot_id,rules_id,site_revision,state,lastUpdateUser)"
                + " VALUES(?,?,?,?,'BUILDING',?)"), run, settings.snapshot(), settings.rules(),
                settings.revision(), settings.actor());
    }

    /** Serialize a maintenance batch with verification and pin the independently supplied inputs. */
    public int checkpoint(String state) throws SQLException {
        // The independent RECHECK runs at REPEATABLE READ in a read-only transaction.
        final String select = "SELECT checkpoint FROM temporal_run WHERE run_id=? AND snapshot_id=? AND rules_id=?"
                + " AND site_revision=? AND state=?";
        Query query = db.isReadOnly() ? jdbc -> jdbc.prepareStatement(select)
                : jdbc -> jdbc.prepareStatement(select + " FOR UPDATE");
        return one(query, r -> r.getInt(1), run, settings.snapshot(), settings.rules(), settings.revision(), state);
    }

    public void claim(EpsilonEnvelope envelope, int file) throws SQLException {
        checkpoint("VERIFIED");
        byte[] bytes = envelope.bytes();
        try {
            String sum = ContentDigests.md5Hex(new ByteArrayInputStream(bytes));
            require(sum.equals(one(jdbc -> jdbc.prepareStatement("SELECT md5sum FROM fileUploadCheck WHERE id=? FOR UPDATE"), r -> r.getString(1), file)));
        } catch (IOException failure) {
            throw new SQLException("Cannot confirm upload identity");
        }
        // Unique per run and byte string, even when two application nodes race.
        saveOriginal("FILE", bytes);
    }

    private void saveOriginal(String kind, byte[] bytes) throws SQLException {
        write(jdbc -> jdbc.prepareStatement("INSERT INTO temporal_original(run_id,digest,evidence_kind,byte_count,sealed,lastUpdateUser)"
                + " VALUES(?,?,?,?,?,?)"), run, hash(bytes), kind, bytes.length, settings.seal(bytes, kind), settings.actor());
    }

    public record Source(int lab, int info, int patient, int file, byte[] bytes) {
        public Source { bytes = bytes.clone(); }
        @Override public byte[] bytes() { return bytes.clone(); }
        @Override public String toString() { return "Source[protected]"; }
    }

    // Never multiply reports across patient routes or accept a generated CDS mirror.
    private static final String SOURCE_COLUMNS = """
            m.lab_id,i.id,m.fileUploadCheck_id,m.message,
              (SELECT COUNT(*) FROM patientLabRouting p WHERE p.lab_no=m.lab_id AND p.lab_type='HL7'),
              (SELECT MIN(p.demographic_no) FROM patientLabRouting p WHERE p.lab_no=m.lab_id AND p.lab_type='HL7'),
              EXISTS(SELECT 1 FROM cds_laboratory_result l WHERE l.nativeLabNo=m.lab_id),
              (SELECT COUNT(*) FROM hl7TextInfo h WHERE h.lab_no=m.lab_id)
            """;
    private static final String SOURCES = "SELECT " + SOURCE_COLUMNS + """
            FROM hl7TextMessage m LEFT JOIN hl7TextInfo i ON i.lab_no=m.lab_id
            WHERE BINARY m.type='EPSILON'
            """;

    private static Source source(ResultSet r) throws SQLException {
        require(r.getInt(8) == 1 && r.getInt(2) > 0 && !r.getBoolean(7));
        int patient = r.getInt(5) == 1 ? Math.max(0, r.getInt(6)) : 0;
        try {
            String body = r.getString(4);
            require(body != null && body.length() <= 2 * EpsilonEnvelope.MAX_BYTES);
            return new Source(r.getInt(1), r.getInt(2), patient, r.getInt(3), Base64.getDecoder().decode(body));
        } catch (IllegalArgumentException invalid) {
            throw new SQLException("Unreadable EPSILON fragment");
        }
    }

    public Source source(int lab) throws SQLException {
        return one(jdbc -> jdbc.prepareStatement(SOURCES + " AND m.lab_id=? FOR UPDATE"), TemporalPilotDao::source, lab);
    }

    public List<Source> batch(int after, int limit) throws SQLException {
        require(limit > 0 && limit <= 100);
        return rows(jdbc -> jdbc.prepareStatement(SOURCES + " AND m.lab_id>? ORDER BY m.lab_id LIMIT ?"), TemporalPilotDao::source, after, limit);
    }

    public void capture(Source source, EpsilonEnvelope file, Fragment group) throws SQLException {
        require(Arrays.equals(group.body().getBytes(UTF_8), source.bytes()));
        insert(source, group, "FILE", hash(file.bytes()), settings.sender());
    }

    void historical(Source source, Fragment group) throws SQLException {
        byte[] digest = hash(source.bytes());
        if (rows(jdbc -> jdbc.prepareStatement("SELECT digest FROM temporal_original WHERE run_id=? AND evidence_kind='FRAGMENT' AND digest=?"),
                r -> r.getBytes(1), run, digest).isEmpty()) saveOriginal("FRAGMENT", source.bytes());
        // A zone configured for new intake cannot establish historical sender rules.
        insert(source, group, "FRAGMENT", digest, Optional.empty());
    }

    private void insert(Source source, Fragment group, String kind, byte[] digest, Optional<ZoneId> sender)
            throws SQLException {
        Clock selected = group.reportClock();
        String disposition = disposition(source, group, sender, kind);
        write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO lab_temporal_report(run_id,lab_no,report_id,patient_no,upload_id,evidence_kind,
                    digest,fragment_hash,message_no,pid_no,sender_zone,source_role,sort_utc,disposition,lastUpdateUser)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """), run, source.lab(), source.info(), source.patient(), source.file(), kind, digest, hash(source.bytes()),
                group.message(), group.patient(), sender.map(ZoneId::getId).orElse(null), selected.role().name(),
                utc(selected.interpret(sender)), disposition, settings.actor());
        try (var insert = db.prepareStatement("""
                INSERT INTO lab_temporal_event(run_id,lab_no,patient_no,obr_no,obx_no,event_role,disposition,
                    source_precision,offset_seconds,token_hash,occurred_utc,lastUpdateUser)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """)) {
            for (Clock clock : group.clocks()) {
                ClinicalMoment value = clock.interpret(sender);
                bind(insert, run, source.lab(), source.patient(), clock.order(), clock.observation(), clock.role().name(),
                        value.status().name(), value.precision().name(), offset(value), digest(clock), utc(value), settings.actor());
                insert.addBatch();
            }
            int[] counts = insert.executeBatch();
            require(counts.length == group.clocks().size() && insert.getWarnings() == null);
            for (int count : counts) require(count == 1 || count == Statement.SUCCESS_NO_INFO);
        }
    }

    static String disposition(Source source, Fragment group, Optional<ZoneId> sender, String kind) {
        if (group.restricted()) return "RESTRICTED";
        if (source.patient() <= 0) return "UNMATCHED";
        if ("FRAGMENT".equals(kind)) return "HISTORICAL";
        if (utc(group.reportClock().interpret(sender)) == null) return "REPORT_REVIEW";
        for (var result : group.results()) {
            if (!result.singleFinalValue()) return "RESULT_REVIEW";
            if (utc(result.clock().interpret(sender)) == null) return "CLOCK_REVIEW";
        }
        return "CANDIDATE";
    }

    private static Integer offset(ClinicalMoment value) {
        return value.suppliedOffset().map(java.time.ZoneOffset::getTotalSeconds).orElse(null);
    }

    private static LocalDateTime utc(ClinicalMoment value) {
        return value.resolvedInstant().map(UtcDateTime::encode).orElse(null);
    }

    private static byte[] digest(Clock clock) {
        return clock.raw() == null ? null : hash(clock.raw().getBytes(UTF_8));
    }

    public record Evidence(Fragment group, String disposition, Optional<ZoneId> sender) {}

    // Share a fixed prepared statement shape across page sizes, including a single report.
    private static final String LABS = " IN (SELECT lab FROM JSON_TABLE(?, '$[*]' COLUMNS(lab INT PATH '$')) AS allowed)";

    private static String ids(java.util.Collection<Integer> labs) {
        return labs.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static final String REPORT = """
            t.message_no,t.pid_no,t.evidence_kind,t.digest,t.fragment_hash,t.sender_zone,
            t.source_role,t.sort_utc,t.disposition,o.sealed,o.byte_count,t.patient_no,t.report_id,t.upload_id,
            (SELECT COUNT(*) FROM lab_temporal_report f WHERE f.run_id=t.run_id AND f.upload_id=t.upload_id
               AND f.evidence_kind='FILE' AND f.digest=t.digest) AS group_count,
            (SELECT u.md5sum FROM fileUploadCheck u WHERE u.id=t.upload_id) AS upload_sum
            FROM lab_temporal_report t JOIN temporal_original o
              ON o.run_id=t.run_id AND o.digest=t.digest AND o.evidence_kind=t.evidence_kind
            """;

    /** Authenticate the file, exact group, patient, event keys, dispositions, offsets and persisted UTC clocks. */
    public Evidence verify(Source source) throws SQLException {
        Evidence evidence = one(jdbc -> jdbc.prepareStatement("SELECT " + REPORT + " WHERE t.run_id=? AND t.lab_no=?"),
                r -> authenticate(source, r), run, source.lab());
        verifyDetails(source.patient(), Map.of(source.lab(), new Expected(evidence)));
        return evidence;
    }

    private Evidence authenticate(Source source, ResultSet r) throws SQLException {
        require(source.patient() == r.getInt("patient_no") && source.info() == r.getInt("report_id")
                && source.file() == r.getInt("upload_id"));
        String kind = r.getString("evidence_kind");
        byte[] original = settings.open(r.getBytes("sealed"), r.getBytes("digest"), kind);
        require(original.length == r.getInt("byte_count") && Arrays.equals(hash(source.bytes()), r.getBytes("fragment_hash")));
        int message = r.getInt("message_no");
        int pid = r.getInt("pid_no");
        Optional<ZoneId> sender = kind.equals("FILE") ? settings.sender() : Optional.empty();
        require(Objects.equals(r.getString("sender_zone"), sender.map(ZoneId::getId).orElse(null)));
        try {
            var groups = EpsilonEnvelope.parse(original).fragments();
            Fragment group = groups.stream().filter(g -> g.message() == message && g.patient() == pid)
                    .findFirst().orElseThrow(() -> new SQLException("Missing patient group"));
            if (kind.equals("FILE")) {
                require(Arrays.equals(group.body().getBytes(UTF_8), source.bytes()));
                require(r.getInt("group_count") == groups.size());
                String sum = ContentDigests.md5Hex(new ByteArrayInputStream(original));
                require(sum.equals(r.getString("upload_sum")));
            } else require(groups.size() == 1 && Arrays.equals(original, source.bytes()));
            Clock report = group.reportClock();
            require(report.role().name().equals(r.getString("source_role"))
                    && Objects.equals(utc(report.interpret(sender)), r.getObject("sort_utc", LocalDateTime.class)));
            String reason = disposition(source, group, sender, kind);
            require(reason.equals(r.getString("disposition")));
            return new Evidence(group, reason, sender);
        } catch (IOException malformed) {
            throw new SQLException("Original temporal evidence cannot be decoded");
        }
    }

    /** Keep only the fields needed for reconciliation, never a page of complete envelopes. */
    private static final class Expected {
        final Optional<ZoneId> sender;
        final Map<String, Clock> clocks = new HashMap<>();
        final Map<String, EpsilonEnvelope.Result> values = new HashMap<>();

        Expected(Evidence evidence) {
            sender = evidence.sender();
            for (Clock c : evidence.group().clocks()) {
                clocks.put(c.order() + "/" + c.observation() + "/" + c.role(), c);
            }
            if ("CANDIDATE".equals(evidence.disposition())) {
                for (var result : evidence.group().results()) {
                    var c = result.clock();
                    values.put(c.order() + "/" + c.observation(), result);
                }
            }
        }
    }

    /** Compare stored events and both active and archived readings with the authenticated reports. */
    private void verifyDetails(int patient, Map<Integer, Expected> reports) throws SQLException {
        String labs = ids(reports.keySet());
        rows(jdbc -> jdbc.prepareStatement("""
                SELECT obr_no,obx_no,event_role,disposition,source_precision,offset_seconds,token_hash,
                       occurred_utc,patient_no,lab_no
                FROM lab_temporal_event WHERE run_id=? AND lab_no
                """ + LABS), r -> {
            Expected expected = reports.get(r.getInt(10));
            Clock clock = expected.clocks.remove(r.getInt(1) + "/" + r.getInt(2) + "/" + r.getString(3));
            require(clock != null && r.getInt(9) == patient);
            ClinicalMoment value = clock.interpret(expected.sender);
            require(value.status().name().equals(r.getString(4)) && value.precision().name().equals(r.getString(5))
                    && Objects.equals(offset(value), r.getObject(6, Integer.class))
                    && Arrays.equals(digest(clock), r.getBytes(7))
                    && Objects.equals(utc(value), r.getObject(8, LocalDateTime.class)));
            return true;
        }, run, labs);
        for (var expected : reports.values()) require(expected.clocks.isEmpty());
        rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.obr_no,t.obx_no,t.value_rep,t.patient_no,t.archive_id,
                       IF(t.archive_id IS NULL,m.dateObserved,d.dateObserved),
                       IF(t.archive_id IS NULL,m.dataField,d.dataField),
                       (SELECT x.val FROM measurementsExt x WHERE x.measurement_id=t.measurement_id AND x.keyval='lab_no'),
                       (SELECT x.val FROM measurementsExt x WHERE x.measurement_id=t.measurement_id AND x.keyval='other_id'),
                       (SELECT x.val FROM measurementsExt x WHERE x.measurement_id=t.measurement_id AND x.keyval='identifier'),
                       t.lab_no
                FROM lab_measurement_time t
                LEFT JOIN measurements m ON m.id=t.measurement_id
                LEFT JOIN measurementsDeleted d ON d.id=t.archive_id
                WHERE t.run_id=? AND t.lab_no
                """ + LABS), row -> {
            int lab = row.getInt(11);
            Expected expected = reports.get(lab);
            int order = row.getInt(1);
            int obx = row.getInt(2);
            var result = expected.values.get(order + "/" + obx);
            require(result != null && row.getInt(3) == 1 && patient == row.getInt(4)
                    && result.values().size() == 1 && result.values().getFirst().equals(row.getString(7)));
            var moment = result.clock().interpret(expected.sender);
            var local = moment.inZone(settings.clinic().zone()).orElseThrow().toLocalDateTime();
            require(moment.precision() == ClinicalMoment.Precision.SECOND
                    && settings.clinic().zone().getRules().getValidOffsets(local).size() == 1
                    && local.equals(row.getObject(6, LocalDateTime.class)));
            if (row.getObject(5) == null) {
                require(Integer.toString(lab).equals(row.getString(8))
                        && ((order - 1) + "-" + (obx - 1)).equals(row.getString(9))
                        && result.identifier().equals(row.getString(10)));
            }
            return true;
        }, run, labs);
    }

    /** A removed or retyped report still belongs to its original work queue. */
    public boolean tracked(int lab) throws SQLException {
        return one(jdbc -> jdbc.prepareStatement("""
                SELECT EXISTS(SELECT 1 FROM lab_temporal_report WHERE run_id=? AND lab_no=?)
                    OR EXISTS(SELECT 1 FROM hl7TextMessage WHERE lab_id=? AND BINARY type='EPSILON')
                """), r -> r.getBoolean(1), run, lab, lab);
    }

    /** A rematch cannot silently relabel the original captured patient. */
    public boolean capturedFor(int lab, int patient) throws SQLException {
        return one(jdbc -> jdbc.prepareStatement("SELECT patient_no FROM lab_temporal_report WHERE run_id=? AND lab_no=? FOR UPDATE"),
                r -> r.getInt(1), run, lab) == patient;
    }

    public long enqueue(int lab, int patient) throws SQLException {
        checkpoint("VERIFIED");
        var prior = rows(jdbc -> jdbc.prepareStatement("SELECT attempt FROM lab_temporal_attempt WHERE run_id=? AND lab_no=?"
                + " AND disposition='PENDING' FOR UPDATE"), r -> r.getLong(1), run, lab);
        require(prior.size() <= 1);
        if (!prior.isEmpty()) finish(prior.getFirst(), "SUPERSEDED");
        try (var insert = db.prepareStatement("""
                INSERT INTO lab_temporal_attempt(run_id,lab_no,patient_no,disposition,lastUpdateUser)
                VALUES(?,?,?,'PENDING',?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            bind(insert, run, lab, patient, settings.actor());
            require(insert.executeUpdate() == 1 && insert.getWarnings() == null);
            try (var keys = insert.getGeneratedKeys()) {
                require(keys.next());
                long id = keys.getLong(1);
                require(id > 0 && !keys.next());
                return id;
            }
        }
    }

    public long immediate(int lab, int patient) throws SQLException {
        require(rows(jdbc -> jdbc.prepareStatement("SELECT patient_no FROM labMeasurementFilingQueue WHERE lab_no=? FOR UPDATE"),
                r -> r.getInt(1), lab).isEmpty());
        return enqueue(lab, patient);
    }

    public long pending(int lab, int patient) throws SQLException {
        var queue = rows(jdbc -> jdbc.prepareStatement("SELECT patient_no FROM labMeasurementFilingQueue WHERE lab_no=? FOR UPDATE"),
                r -> r.getInt(1), lab);
        if (queue.isEmpty() || queue.getFirst() != patient) return 0;
        checkpoint("VERIFIED");
        var ids = rows(jdbc -> jdbc.prepareStatement("SELECT attempt,patient_no,disposition FROM lab_temporal_attempt WHERE run_id=? AND lab_no=?"
                        + " ORDER BY attempt DESC LIMIT 1 FOR UPDATE"),
                r -> r.getInt(2) == patient && "PENDING".equals(r.getString(3)) ? r.getLong(1) : 0L, run, lab);
        return ids.isEmpty() ? 0 : ids.getFirst();
    }

    public void finish(long attempt, String state) throws SQLException {
        write(jdbc -> jdbc.prepareStatement("UPDATE lab_temporal_attempt SET disposition=?,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP"
                        + " WHERE run_id=? AND attempt=? AND disposition='PENDING'"), state, settings.actor(), run, attempt);
    }

    public void link(long attempt, int lab, int patient, int measurement, int order, int observation, int repetition)
            throws SQLException {
        write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO lab_measurement_time(run_id,lab_no,patient_no,obr_no,obx_no,value_rep,
                    attempt,measurement_id,lastUpdateUser) VALUES(?,?,?,?,?,?,?,?,?)
                """), run, lab, patient, order, observation, repetition, attempt, measurement, settings.actor());
    }

    public boolean linked(int measurement, int lab, int patient) throws SQLException {
        return one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM lab_measurement_time WHERE run_id=? AND measurement_id=?"
                        + " AND lab_no=? AND patient_no=? AND archive_id IS NULL"),
                r -> r.getInt(1), run, measurement, lab, patient) == 1;
    }

    public void archive(int measurement, int patient, int archive) throws SQLException {
        write(jdbc -> jdbc.prepareStatement("UPDATE lab_measurement_time SET archive_id=?,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP"
                        + " WHERE run_id=? AND measurement_id=? AND patient_no=? AND archive_id IS NULL"),
                archive, settings.actor(), run, measurement, patient);
    }

    /**
     * Restricted comparison only. Supply report IDs authorized by the chart service.
     * Read routing, evidence and the chart in one snapshot. Never infer a complete
     * history from a partial filing, a missing event or a stale projection.
     */
    public TemporalObservationHistory observations(int patient, java.util.Set<Integer> authorized) throws SQLException {
        require(patient > 0 && authorized.size() <= 256);
        var history = new ArrayList<TemporalObservationHistory.Observation>();
        if (authorized.isEmpty()) return new TemporalObservationHistory(history);
        require(db.getTransactionIsolation() == Connection.TRANSACTION_REPEATABLE_READ);
        settings.requireVerifiedRun(db);
        record Report(int lab, boolean held, boolean archived) {}
        var reports = rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no,
                       (t.disposition <> 'CANDIDATE' OR NOT (a.disposition <=> 'FILED')
                        OR EXISTS(SELECT 1 FROM labMeasurementFilingQueue q WHERE q.lab_no=t.lab_no)),
                       EXISTS(SELECT 1 FROM lab_measurement_time v WHERE v.attempt=a.attempt AND v.archive_id IS NOT NULL)
                FROM lab_temporal_report t
                JOIN hl7TextMessage m ON m.lab_id=t.lab_no AND BINARY m.type='EPSILON'
                JOIN patientLabRouting p ON p.lab_no=t.lab_no AND p.lab_type='HL7' AND p.demographic_no=t.patient_no
                LEFT JOIN lab_temporal_attempt a ON a.attempt=(SELECT MAX(w.attempt) FROM lab_temporal_attempt w
                    WHERE w.run_id=t.run_id AND w.lab_no=t.lab_no)
                WHERE t.run_id=? AND t.patient_no=? AND t.disposition NOT IN ('RESTRICTED','UNMATCHED')
                    AND (SELECT COUNT(*) FROM patientLabRouting r WHERE r.lab_no=t.lab_no AND r.lab_type='HL7')=1
                    AND NOT EXISTS(SELECT 1 FROM cds_laboratory_result l WHERE l.nativeLabNo=t.lab_no)
                    AND (a.disposition IS NULL OR a.disposition NOT IN ('LAB_REMOVED','PATIENT_CHANGED','NOT_CURRENT'))
                    AND t.lab_no
                """ + LABS), r -> new Report(r.getInt(1), r.getBoolean(2), r.getBoolean(3)), run, patient, ids(authorized));
        if (reports.isEmpty()) return new TemporalObservationHistory(history);
        verifyLinks(ids(reports.stream().map(Report::lab).toList()));
        var heldByLab = new HashMap<Integer, Boolean>();
        for (var report : reports) {
            if (!report.archived()) heldByLab.put(report.lab(), report.held());
        }
        if (heldByLab.isEmpty()) return new TemporalObservationHistory(history);

        // Stream the two large payloads together, after authorization. No nested queries
        // while the driver is fetching rows. Reconcile all events and links before return.
        var expected = new HashMap<Integer, Expected>();
        rows(1, jdbc -> jdbc.prepareStatement("SELECT " + SOURCE_COLUMNS + "," + REPORT + """
                JOIN hl7TextMessage m ON m.lab_id=t.lab_no AND BINARY m.type='EPSILON'
                LEFT JOIN hl7TextInfo i ON i.lab_no=m.lab_id
                WHERE t.run_id=? AND t.lab_no
                """ + LABS), row -> {
            var source = source(row);
            require(source.patient() == patient && heldByLab.containsKey(source.lab()));
            var evidence = authenticate(source, row);
            require(expected.put(source.lab(), new Expected(evidence)) == null);
            for (var result : evidence.group().results()) {
                var clock = result.clock();
                var moment = clock.interpret(evidence.sender());
                history.add(new TemporalObservationHistory.Observation(source.lab(), clock.order(), clock.observation(),
                        moment.status(), moment.precision(), moment.resolvedInstant(), heldByLab.get(source.lab())));
            }
            return true;
        }, run, ids(heldByLab.keySet()));
        require(expected.size() == heldByLab.size());
        verifyDetails(patient, expected);
        return new TemporalObservationHistory(history);
    }

    /** Verify the entire generation during conversion or one authorized page during comparison. */
    public void verifyLinks() throws SQLException {
        verifyLinks(null);
    }

    // Only offline reconciliation passes null for all reports. Comparison always binds the visible IDs.
    private void verifyLinks(String labs) throws SQLException {
        require(one(jdbc -> jdbc.prepareStatement("""
                SELECT COUNT(*) FROM lab_measurement_time t
                LEFT JOIN measurements m ON m.id=t.measurement_id
                LEFT JOIN measurementsDeleted d ON d.id=t.archive_id
                JOIN lab_temporal_attempt a ON a.attempt=t.attempt
                JOIN lab_temporal_event e ON e.run_id=t.run_id AND e.lab_no=t.lab_no AND e.patient_no=t.patient_no
                    AND e.obr_no=t.obr_no AND e.obx_no=t.obx_no AND e.event_role=t.event_role
                WHERE t.run_id=? AND (? IS NULL OR t.lab_no
                """ + LABS + """
                ) AND (a.disposition<>'FILED' OR e.disposition<>'RESOLVED'
                    OR (t.archive_id IS NULL AND (m.id IS NULL OR NOT (m.demographicNo <=> t.patient_no)))
                    OR (t.archive_id IS NOT NULL AND (m.id IS NOT NULL OR d.id IS NULL
                        OR NOT (d.originalId <=> t.measurement_id) OR NOT (d.demographicNo <=> t.patient_no))))
                """), r -> r.getLong(1), run, labs, labs) == 0);
        require(one(jdbc -> jdbc.prepareStatement("""
                SELECT COUNT(*) FROM lab_temporal_report f
                JOIN measurementsExt x ON x.keyval='lab_no' AND x.val=CAST(f.lab_no AS CHAR)
                JOIN measurements m ON m.id=x.measurement_id
                LEFT JOIN lab_measurement_time t ON t.run_id=f.run_id AND t.lab_no=f.lab_no
                    AND t.measurement_id=m.id AND t.archive_id IS NULL
                WHERE f.run_id=? AND (? IS NULL OR f.lab_no
                """ + LABS + """
                ) AND f.evidence_kind='FILE' AND t.measurement_id IS NULL
                """), r -> r.getLong(1), run, labs, labs) == 0);
        // All observations in one filing move to the archive together. Only the newest
        // successful filing can be live, even when a later attempt was held for review.
        require(one(jdbc -> jdbc.prepareStatement("""
                SELECT COUNT(*) FROM lab_temporal_attempt a
                WHERE a.run_id=? AND (? IS NULL OR a.lab_no
                """ + LABS + """
                ) AND a.disposition='FILED'
                AND ((SELECT COUNT(*) FROM lab_measurement_time t WHERE t.attempt=a.attempt)
                     <> (SELECT COUNT(*) FROM lab_temporal_event e WHERE e.run_id=a.run_id
                         AND e.lab_no=a.lab_no AND e.event_role='OBSERVATION')
                    OR (EXISTS(SELECT 1 FROM lab_measurement_time t WHERE t.attempt=a.attempt AND t.archive_id IS NULL)
                        AND (EXISTS(SELECT 1 FROM lab_measurement_time t
                                    WHERE t.attempt=a.attempt AND t.archive_id IS NOT NULL)
                            OR EXISTS(SELECT 1 FROM lab_temporal_attempt newer
                                      WHERE newer.run_id=a.run_id AND newer.lab_no=a.lab_no
                                        AND newer.disposition='FILED' AND newer.attempt>a.attempt))))
                """), r -> r.getLong(1), run, labs, labs) == 0);
    }
}
