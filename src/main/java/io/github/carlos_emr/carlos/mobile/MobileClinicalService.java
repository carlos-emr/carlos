/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileVisits.Visit;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.sql.Time;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Read-only clinical projections for CARLOS Mobile.
 * Uses SQL keyset pagination for bounded O(page) queries, enforces live chart/scope/facility checks,
 * translates both Spring and JPA storage failures into audited 503 cooldowns, and withholds results
 * if the independent read audit fails.
 */
@Service
public class MobileClinicalService {
    static final int PAGE = 25;
    private static final int BATCH = 100;
    private static final int MAX_BATCHES = 50;

    private final MobileSettings settings;
    private final ScheduleManager schedule;
    private final AppointmentManager appointments;
    private final DemographicManager patients;
    private final DemographicMergedDao merged;
    private final SecurityInfoManager policy;
    private final TransactionTemplate snapshot;
    private final MobileMetrics metrics;
    private volatile Instant unavailableUntil = Instant.EPOCH;

    /** Connects clinical reads to the read-only snapshot transaction manager and telemetry. */
    @Autowired
    public MobileClinicalService(MobileSettings settings, ScheduleManager schedule, AppointmentManager appointments,
                                 DemographicManager patients, DemographicMergedDao merged, SecurityInfoManager policy,
                                 PlatformTransactionManager tm, MobileMetrics metrics) {
        this.settings = settings;
        this.schedule = schedule;
        this.appointments = appointments;
        this.patients = patients;
        this.merged = merged;
        this.policy = policy;
        this.metrics = metrics == null ? new MobileMetrics() : metrics;
        this.snapshot = new TransactionTemplate(tm);
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(Isolation.REPEATABLE_READ.value());
        this.snapshot.setTimeout(5);
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record Scheduled(String appointmentRef, String start, long durationMinutes, String status, String patientLabel) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record Card(String patientRef, String name, String birthDate, String secondaryIdentifier) {}
    record History(String start, String status) {}
    record Page<T>(List<T> items, String nextCursor) {}
    private record ReadResult(Object body, String demographic, LocalDate clinicDay) {}

    boolean isCircuitOpen() {
        return Instant.now().isBefore(unavailableUntil);
    }

    /** Advertise clinical scopes only when enabled, mapped and outside the 30-second failure cooldown. */
    List<String> features(MobileSettings.Config config, Set<String> scopes) {
        boolean ready = config.clinical() && settings.mappingConfigured() && !isCircuitOpen();
        return MobileSettings.SCOPES.stream()
                .filter(scope -> scopes.contains(scope) && ("profile.read".equals(scope) || ready)).toList();
    }

    /**
     * Reads statuses or a schedule with {@code schedule.read}. A card also requires
     * {@code patient.basic.read}, and history requires all three clinical scopes. The caller
     * supplies an authenticated grant with current rights. The result is released only after the
     * independent read audit commits. A failed audit raises {@code audit_unavailable}, including
     * when recording a rejected request.
     */
    public Object read(MobileGrantsService.Access access, MobileSettings.Config config, String operation, String ref,
                       Map<String, String> parameters, Locale locale) {
        try {
            if (!access.scopes().contains("schedule.read")
                    || ref != null && !access.scopes().contains("patient.basic.read")
                    || "history".equals(operation) && !access.scopes().contains("appointment.history.read")) {
                throw new MobileError(403, "insufficient_scope");
            }
            if (!config.clinical()) throw new MobileError(503, "clinical_suspended");
            if (!settings.mappingConfigured()) throw new MobileError(503, "clinic_mapping_unavailable");
            ReadResult result = snapshot.execute(ignored -> query(access, config, operation, ref, parameters, locale));
            // Release the read connection before the independent audit borrows from the same pool.
            audit(access, operation, ref, "authorized", result.demographic(), result.clinicDay());
            unavailableUntil = Instant.EPOCH;
            return result.body();
        } catch (MobileError error) {
            if (!"audit_unavailable".equals(error.code)) {
                audit(access, operation, ref, error.code);
            }
            throw error;
        } catch (jakarta.ws.rs.ForbiddenException denied) {
            audit(access, operation, ref, "forbidden");
            throw new MobileError(403, "forbidden");
        } catch (DataAccessException | TransactionException | PersistenceException error) {
            unavailableUntil = Instant.now().plusSeconds(30);
            metrics.recordStorageFailure();
            audit(access, operation, ref, "storage_unavailable");
            throw new MobileError(503, "storage_unavailable");
        }
    }

    private ReadResult query(MobileGrantsService.Access access, MobileSettings.Config config, String operation, String ref,
                             Map<String, String> parameters, Locale locale) {
        MobileVisits codes;
        try {
            codes = new MobileVisits(settings.statuses(), schedule.getStatusCatalogue(access.actor(), true));
        } catch (MobileError unavailable) {
            unavailableUntil = Instant.now().plusSeconds(30);
            throw unavailable;
        } catch (UnsupportedOperationException unsupported) {
            unavailableUntil = Instant.now().plusSeconds(30);
            throw new MobileError(503, "schedule_unavailable");
        }
        var query = new Query(access, config.zone(), codes, settings.referenceKeyId());
        return switch (operation) {
            case "statuses" -> new ReadResult(Map.of("items", codes.legend(locale)), null, null);
            case "schedule" -> query.schedule(parameters.get("date"), parameters.get("cursor"));
            case "card" -> query.linked(ref, false, null);
            case "history" -> query.linked(ref, true, parameters.get("cursor"));
            default -> throw new MobileError(404, "not_found");
        };
    }

    void audit(MobileGrantsService.Access access, String operation, String ref, String result) {
        audit(access, operation, ref, result, null, null);
    }

    private void audit(MobileGrantsService.Access access, String operation, String ref, String result,
                       String demographic, LocalDate clinicDay) {
        var actor = access.actor();
        try {
            LogAction.addLogStrictInNewTransaction(actor, "Mobile." + operation, result,
                    MobileProof.digest(access.grant().id() + ":" + (ref == null ? operation : ref)), demographic,
                    "login=" + actor.getLoggedInSecurity().getId() + " facility=" + actor.getCurrentFacility().getId()
                            + (clinicDay == null ? "" : " date=" + clinicDay));
        } catch (RuntimeException failure) {
            unavailableUntil = Instant.now().plusSeconds(30);
            metrics.recordAuditFailure();
            throw new MobileError(503, "audit_unavailable");
        }
    }

    /** Caches only for this request. Membership is not a booking location. */
    private final class Query {
        private final MobileGrantsService.Access access;
        private final LoggedInInfo actor;
        private final String grant;
        private final ZoneId zone;
        private final LocalDate today;
        private final MobileVisits codes;
        private final String keyId;

        Query(MobileGrantsService.Access access, ZoneId zone, MobileVisits codes, String keyId) {
            this.access = access;
            this.actor = access.actor();
            this.grant = access.grant().id();
            this.zone = zone;
            this.today = LocalDate.now(zone);
            this.codes = codes;
            this.keyId = keyId;
        }

        private boolean named() {
            return access.scopes().contains("patient.basic.read")
                    && policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null);
        }

        private boolean inRange(LocalDate day) {
            return !day.isBefore(today.minusDays(7)) && !day.isAfter(today.plusDays(7));
        }

        private Visit eligible(VisitRow row, boolean historical) {
            if (row == null) throw new MobileError(503, "invalid_appointment");
            if (row.patient() == null || row.patient() <= 0 || !actor.getLoggedInProviderNo().equals(row.provider())
                    || codes.excluded(row.status(), historical)) return null;
            if (row.program() == null || row.program() <= 0 || row.facility() == null || row.facility() <= 0) {
                throw new MobileError(503, "facility_mapping_unavailable");
            }
            if (!row.facility().equals(actor.getCurrentFacility().getId())) return null;
            String status = codes.resolve(row.status(), historical);
            if (status == null) return null;
            return historical ? MobileVisits.history(row, zone, status) : MobileVisits.project(row, zone, status);
        }

        ReadResult schedule(String date, String cursor) {
            if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new MobileError(400, "invalid_date");
            LocalDate day;
            try {
                day = LocalDate.parse(date);
            } catch (DateTimeException invalid) {
                throw new MobileError(400, "invalid_date");
            }
            if (!inRange(day)) throw new MobileError(400, "invalid_date");
            var boundary = MobileReferences.openKeyset(cursor, grant, date, day);
            Time afterStart = boundary == null ? null : Time.valueOf(boundary.start());
            Integer afterId = boundary == null ? null : boundary.id();

            var collected = new ArrayList<Visit>(PAGE + 1);
            var visible = new HashSet<Integer>();
            for (int batchIndex = 0; collected.size() <= PAGE; batchIndex++) {
                if (batchIndex >= MAX_BATCHES) throw new MobileError(503, "schedule_unavailable");
                List<VisitRow> source;
                try {
                    source = schedule.getOwnDayPage(actor, Date.valueOf(day), afterStart, afterId, BATCH);
                } catch (UnsupportedOperationException unsupported) {
                    throw new MobileError(503, "schedule_unavailable");
                }
                if (source == null || source.size() > BATCH) throw new MobileError(503, "schedule_unavailable");
                if (source.isEmpty()) break;
                var candidates = new HashSet<Integer>();
                for (var row : source) {
                    if (row == null) throw new MobileError(503, "invalid_appointment");
                    if (row.patient() != null && row.patient() > 0) candidates.add(row.patient());
                }
                var hidden = candidates.isEmpty() ? Set.<Integer>of() : merged.findCurrentMergedIds(candidates);
                for (var row : source) {
                    if (row.patient() == null || hidden.contains(row.patient())) continue;
                    var visit = eligible(row, false);
                    if (visit == null) continue;
                    if (!day.equals(visit.start().toLocalDate())) throw new MobileError(503, "invalid_visit_date");
                    collected.add(visit);
                    if (collected.size() <= PAGE) visible.add(visit.patient());
                    if (collected.size() > PAGE) break;
                }
                if (source.size() < BATCH) break;
                var tail = source.getLast();
                if (tail.id() == null || tail.start() == null) throw new MobileError(503, "invalid_appointment");
                afterStart = Time.valueOf(LocalTime.parse(tail.start()));
                afterId = tail.id();
            }

            boolean hasMore = collected.size() > PAGE;
            var pageRows = hasMore ? collected.subList(0, PAGE) : collected;
            Map<Integer, String> names;
            try {
                names = visible.isEmpty() || !named() ? Map.of() : patients.getReadablePatientLabels(actor, visible);
            } catch (UnsupportedOperationException unsupported) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            if (names == null || !visible.containsAll(names.keySet())
                    || names.values().stream().anyMatch(v -> v != null && v.isBlank())) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            var items = pageRows.stream().map(v -> new Scheduled(
                    MobileReferences.reference("visit", grant, v.id(), v.patient(), keyId),
                    v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    v.duration(), v.status(), names.get(v.patient()))).toList();
            String next = null;
            if (hasMore) {
                var last = pageRows.getLast();
                next = MobileReferences.keysetCursor(grant, date, day,
                        last.start().toLocalDate(), last.start().toLocalTime(), last.id(), keyId);
            }
            return new ReadResult(new Page<>(items, next), null, day);
        }

        ReadResult linked(String ref, boolean history, String cursor) {
            var link = MobileReferences.visit(history ? "patient" : "visit", grant, ref);
            int patient = link.patient();
            if (!AppointmentPatientAccess.canReadStrict(actor, policy, patient)
                    || !merged.findCurrentByDemographicNo(patient).isEmpty() || !named()
                    || !policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", Integer.toString(patient))) {
                throw absent();
            }
            VisitRow source;
            try {
                source = appointments.getOwnVisit(actor, patient, link.visit());
            } catch (jakarta.ws.rs.ForbiddenException | jakarta.ws.rs.BadRequestException hidden) {
                throw absent();
            } catch (UnsupportedOperationException unsupported) {
                throw new MobileError(503, "schedule_unavailable");
            }
            if (source == null || !Integer.valueOf(patient).equals(source.patient())) throw absent();
            Visit visit = eligible(source, false);
            if (visit == null || !inRange(visit.start().toLocalDate())) throw absent();
            DemographicHeaderDTO header;
            try {
                header = patients.getHeaderForAuditedRead(actor, patient);
            } catch (UnsupportedOperationException unsupported) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            if (header == null || !Integer.valueOf(patient).equals(header.getDemographicNo())
                    || "DE".equals(header.getPatientStatus())) throw absent();
            if (!history) {
                var card = new Card(MobileReferences.reference("patient", grant, visit.id(), patient, keyId),
                        header.getFormattedName(), MobileVisits.birth(header),
                        settings.chartNumberApproved() ? header.getChartNo() : null);
                return new ReadResult(card, Integer.toString(patient), null);
            }
            var boundary = MobileReferences.openKeyset(cursor, grant, ref, today);
            LocalDate start = today.minusMonths(12);
            Date beforeDate = boundary == null ? null : Date.valueOf(boundary.date());
            Time beforeStart = boundary == null ? null : Time.valueOf(boundary.start());
            Integer beforeId = boundary == null ? null : boundary.id();

            var collected = new ArrayList<Visit>(PAGE + 1);
            for (int batchIndex = 0; collected.size() <= PAGE; batchIndex++) {
                if (batchIndex >= MAX_BATCHES) throw new MobileError(503, "history_unavailable");
                List<VisitRow> batch;
                try {
                    batch = appointments.getOwnHistoryPage(actor, patient, Date.valueOf(start), Date.valueOf(today),
                            beforeDate, beforeStart, beforeId, BATCH);
                } catch (UnsupportedOperationException unsupported) {
                    throw new MobileError(503, "history_unavailable");
                }
                if (batch == null || batch.size() > BATCH) throw new MobileError(503, "history_unavailable");
                if (batch.isEmpty()) break;
                for (var row : batch) {
                    if (row == null || !Integer.valueOf(patient).equals(row.patient())) {
                        throw new MobileError(503, "history_unavailable");
                    }
                    var entry = eligible(row, true);
                    if (entry != null) {
                        LocalDate date = entry.start().toLocalDate();
                        if (date.isBefore(start) || date.isAfter(today)) throw new MobileError(503, "invalid_visit_date");
                        collected.add(entry);
                        if (collected.size() > PAGE) break;
                    }
                }
                if (batch.size() < BATCH) break;
                var tail = batch.getLast();
                if (tail.id() == null || tail.date() == null || tail.start() == null) {
                    throw new MobileError(503, "history_unavailable");
                }
                beforeDate = Date.valueOf(LocalDate.parse(tail.date()));
                beforeStart = Time.valueOf(LocalTime.parse(tail.start()));
                beforeId = tail.id();
            }
            boolean hasMore = collected.size() > PAGE;
            var pageRows = hasMore ? collected.subList(0, PAGE) : collected;
            var items = pageRows.stream()
                    .map(v -> new History(v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), v.status()))
                    .toList();
            String next = null;
            if (hasMore) {
                var last = pageRows.getLast();
                next = MobileReferences.keysetCursor(grant, ref, today,
                        last.start().toLocalDate(), last.start().toLocalTime(), last.id(), keyId);
            }
            return new ReadResult(new Page<>(items, next), Integer.toString(patient), null);
        }
    }

    private static MobileError absent() {
        return new MobileError(404, "not_found");
    }
}
