/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static io.github.carlos_emr.carlos.temporal.TemporalPilotDao.require;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.zone.ZoneRulesProvider;
import java.util.List;

/**
 * Offline maintenance on a quiesced restore. Commit data and the cursor together.
 * Every resume re-reads lower keys. Never replay a historical clinical write.
 */
public final class TemporalConversionService {
    public enum Mode { PROFILE, INITIALIZE, APPLY, VERIFY, RECHECK, RETIRE }
    public record Totals(long reports, long clocks, long unknown, long restricted) {}
    private final Connection db;
    private final TemporalRehearsal settings;
    private final TemporalPilotDao dao;

    /** The caller supplies a dedicated, already validated connection with auto-commit off. */
    public TemporalConversionService(Connection db, TemporalRehearsal settings) throws SQLException {
        this.db = db;
        this.settings = settings;
        this.dao = new TemporalPilotDao(db, settings);
    }

    public Totals execute(Mode mode) throws SQLException {
        try {
            if (mode == Mode.INITIALIZE) {
                String id = settings.clinic().zone().getId();
                if (dao.rows(jdbc -> jdbc.prepareStatement("SELECT revision FROM temporal_configuration FOR UPDATE"), r -> r.getLong(1)).isEmpty()) {
                    dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO temporal_configuration(zone_id,revision,tzdb_version,lastUpdateUser)"
                                    + " VALUES(?,?,?,?)"), id, settings.revision(),
                            ZoneRulesProvider.getVersions(id).lastKey(), settings.actor());
                } else {
                    require(dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM temporal_configuration WHERE zone_id=? AND revision=?"
                                    + " AND tzdb_version=?"), r -> r.getLong(1), id, settings.revision(),
                            ZoneRulesProvider.getVersions(id).lastKey()) == 1);
                }
                dao.begin();
                db.commit();
                return new Totals(0, 0, 0, 0);
            }
            if (mode == Mode.VERIFY || mode == Mode.RETIRE) {
                // Serialize generation changes before taking any snapshot reads.
                require(dao.one(jdbc -> jdbc.prepareStatement("SELECT revision FROM temporal_configuration WHERE singleton=1 FOR UPDATE"),
                        r -> r.getLong(1)) == settings.revision());
                require(dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM lab_temporal_attempt WHERE disposition='PENDING'"),
                        r -> r.getLong(1)) == 0);
            }
            if (mode == Mode.RETIRE) {
                dao.checkpoint("VERIFIED");
                require(dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM labMeasurementFilingQueue"), r -> r.getLong(1)) == 0);
                state("RETIRED");
                db.commit();
                return new Totals(0, 0, 0, 0);
            }
            boolean applying = mode == Mode.APPLY;
            boolean checking = mode == Mode.VERIFY || mode == Mode.RECHECK;
            int previous = mode == Mode.PROFILE ? 0 :
                    dao.checkpoint(mode == Mode.RECHECK ? "VERIFIED" : "BUILDING");
            int cursor = 0;
            long count = 0;
            long clocks = 0;
            long unknown = 0;
            long restricted = 0;
            boolean sawPrevious = previous == 0;
            while (true) {
                List<TemporalPilotDao.Source> batch = dao.batch(cursor, 16);
                if (batch.isEmpty()) break;
                for (var source : batch) {
                    require(source.lab() > cursor);
                    cursor = source.lab();
                    if (cursor == previous) sawPrevious = true;
                    var group = historicalGroup(source);
                    if (applying && cursor > previous) dao.historical(source, group);
                    if (applying || checking) {
                        var evidence = dao.verify(source);
                        group = evidence.group();
                    }
                    count++;
                    clocks += group.clocks().size();
                    if (source.patient() == 0) unknown++;
                    if (group.restricted()) restricted++;
                }
                if (applying && cursor > previous) {
                    require(sawPrevious);
                    dao.write(jdbc -> jdbc.prepareStatement("UPDATE temporal_run SET checkpoint=?,lastUpdateDate=CURRENT_TIMESTAMP,lastUpdateUser=?"
                                    + " WHERE run_id=? AND checkpoint=? AND state='BUILDING'"),
                            cursor, settings.actor(), dao.run, previous);
                    db.commit();
                    previous = cursor;
                    require(dao.checkpoint("BUILDING") == cursor);
                }
            }
            if (checking || applying) {
                require(sawPrevious && (mode == Mode.RECHECK || cursor == previous));
                require(count == dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM lab_temporal_report WHERE run_id=?"),
                        r -> r.getLong(1), dao.run));
                require(clocks == dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM lab_temporal_event WHERE run_id=?"),
                        r -> r.getLong(1), dao.run));
                require(dao.one(jdbc -> jdbc.prepareStatement("""
                        SELECT COUNT(*) FROM temporal_original o WHERE o.run_id=? AND NOT EXISTS
                            (SELECT 1 FROM lab_temporal_report t WHERE t.run_id=o.run_id
                            AND t.evidence_kind=o.evidence_kind AND t.digest=o.digest)
                        """), r -> r.getLong(1), dao.run) == 0);
                dao.verifyLinks();
            }
            if (mode == Mode.VERIFY) {
                require(dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM labMeasurementFilingQueue"), r -> r.getLong(1)) == 0);
                require(dao.one(jdbc -> jdbc.prepareStatement("SELECT COUNT(*) FROM temporal_run WHERE state='VERIFIED'"), r -> r.getLong(1)) == 0);
                state("VERIFIED");
                db.commit();
            } else {
                db.rollback();
            }
            return new Totals(count, clocks, unknown, restricted);
        } catch (SQLException | RuntimeException | Error error) {
            db.rollback();
            throw error;
        }
    }

    private void state(String state) throws SQLException {
        dao.write(jdbc -> jdbc.prepareStatement("UPDATE temporal_run SET state=?,lastUpdateUser=?,lastUpdateDate=CURRENT_TIMESTAMP WHERE run_id=?"),
                state, settings.actor(), dao.run);
    }

    private static EpsilonEnvelope.Fragment historicalGroup(TemporalPilotDao.Source source) throws SQLException {
        try {
            var envelope = EpsilonEnvelope.parse(source.bytes());
            require(envelope.fragments().size() == 1);
            return envelope.fragments().getFirst();
        } catch (IOException invalid) {
            throw new SQLException("Unreadable historical EPSILON group. Preserve it for review.");
        }
    }
}
