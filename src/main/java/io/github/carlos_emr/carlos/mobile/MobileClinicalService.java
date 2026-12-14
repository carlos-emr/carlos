/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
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
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.sql.Time;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Read-only clinical projections for CARLOS Mobile.
 * Scans bounded SQL keyset batches, enforces live chart/scope/facility checks,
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

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Scheduled(String appointmentRef, String start, long durationMinutes, String status, String patientLabel) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Card(String patientRef, String name, String birthDate, String secondaryIdentifier) {}
    record History(String start, String status) {}
    record Page<T>(List<T> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {}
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

    private MobileError unsupportedManager(String code) {
        unavailableUntil = Instant.now().plusSeconds(30);
        return new MobileError(503, code);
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
            throw unsupportedManager("schedule_unavailable");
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
                    "login=" + actor.getLoggedInSecurity().getId() + " facility=" + access.grant().device().facility()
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
            if (!row.facility().equals(access.grant().device().facility())) return null;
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
            MessageDigest digest = DigestUtils.getSha256Digest();
            var page = new VisitPage<>(date, day, cursor, (visit, label) -> new Scheduled(
                    MobileReferences.reference("visit", grant, visit.id(), visit.patient(), keyId),
                    visit.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    visit.duration(), visit.status(), label));
            Time afterStart = null;
            Integer afterId = null;
            for (int i = 0; i < MAX_BATCHES; i++) {
                ScheduleManager.DayPage batch;
                try {
                    batch = schedule.getOwnDayPage(actor, Date.valueOf(day), afterStart, afterId, BATCH);
                } catch (UnsupportedOperationException unsupported) {
                    throw unsupportedManager("schedule_unavailable");
                }
                if (batch == null || batch.rows().size() > BATCH) throw new MobileError(503, "schedule_unavailable");
                addScheduleBatch(page, day, batch.rows(), digest);
                if (batch.next() == null) return new ReadResult(page.finish(digest), null, day);
                afterStart = Time.valueOf(MobileVisits.time(batch.next().start()));
                afterId = batch.next().id();
            }
            throw new MobileError(503, "schedule_unavailable");
        }

        private void addScheduleBatch(VisitPage<Scheduled> page, LocalDate day, List<VisitRow> source,
                                      MessageDigest digest) {
            var candidates = new HashSet<Integer>();
            for (var row : source) {
                if (row == null) throw new MobileError(503, "invalid_appointment");
                if (row.patient() != null && row.patient() > 0) candidates.add(row.patient());
            }
            if (candidates.isEmpty()) return;
            var hidden = merged.findCurrentMergedIds(candidates);
            var visits = new ArrayList<Visit>();
            var visible = new HashSet<Integer>();
            for (var row : source) {
                if (row.patient() == null || hidden.contains(row.patient())) continue;
                var visit = eligible(row, false);
                if (visit == null) continue;
                if (!day.equals(visit.start().toLocalDate())) throw new MobileError(503, "invalid_visit_date");
                visits.add(visit);
                visible.add(visit.patient());
            }
            Map<Integer, String> names;
            try {
                names = visible.isEmpty() || !named() ? Map.of() : patients.getReadablePatientLabels(actor, visible);
            } catch (UnsupportedOperationException unsupported) {
                throw unsupportedManager("patient_lookup_unavailable");
            }
            if (names == null || !visible.containsAll(names.keySet())
                    || names.values().stream().anyMatch(v -> v != null && v.isBlank())) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            for (var visit : visits) page.add(visit, names.get(visit.patient()), digest);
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
                throw unsupportedManager("schedule_unavailable");
            }
            if (source == null || !Integer.valueOf(patient).equals(source.patient())) throw absent();
            Visit visit = eligible(source, false);
            if (visit == null || !inRange(visit.start().toLocalDate())) throw absent();
            DemographicHeaderDTO header;
            try {
                header = patients.getHeaderForAuditedRead(actor, patient);
            } catch (UnsupportedOperationException unsupported) {
                throw unsupportedManager("patient_lookup_unavailable");
            }
            if (header == null || !Integer.valueOf(patient).equals(header.getDemographicNo())
                    || "DE".equals(header.getPatientStatus())) throw absent();
            if (!history) {
                var card = new Card(MobileReferences.reference("patient", grant, visit.id(), patient, keyId),
                        header.getFormattedName(), MobileVisits.birth(header),
                        settings.chartNumberApproved() ? header.getChartNo() : null);
                return new ReadResult(card, Integer.toString(patient), null);
            }
            MessageDigest digest = DigestUtils.getSha256Digest();
            var page = new VisitPage<>(ref, today, cursor, (visitEntry, label) -> new History(
                    visitEntry.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), visitEntry.status()));
            LocalDate start = today.minusMonths(12);
            Date beforeDate = null;
            Time beforeStart = null;
            Integer beforeId = null;
            for (int i = 0; i < MAX_BATCHES; i++) {
                List<VisitRow> batch;
                try {
                    batch = appointments.getOwnHistoryPage(actor, patient, access.grant().device().facility(),
                            Date.valueOf(start), Date.valueOf(today), beforeDate, beforeStart, beforeId, BATCH);
                } catch (UnsupportedOperationException unsupported) {
                    throw unsupportedManager("history_unavailable");
                }
                if (batch == null || batch.size() > BATCH) throw new MobileError(503, "history_unavailable");
                for (var row : batch) {
                    if (row == null || !Integer.valueOf(patient).equals(row.patient())) {
                        throw new MobileError(503, "history_unavailable");
                    }
                    var entry = eligible(row, true);
                    if (entry != null) {
                        LocalDate date = entry.start().toLocalDate();
                        if (date.isBefore(start) || date.isAfter(today)) throw new MobileError(503, "invalid_visit_date");
                        page.add(entry, null, digest);
                    }
                }
                if (batch.size() < BATCH) return new ReadResult(page.finish(digest), Integer.toString(patient), null);
                var tail = batch.getLast();
                if (tail.id() == null) throw new MobileError(503, "history_unavailable");
                beforeDate = Date.valueOf(MobileVisits.day(tail.date()));
                beforeStart = Time.valueOf(MobileVisits.time(tail.start()));
                beforeId = tail.id();
            }
            throw new MobileError(503, "history_unavailable");
        }

        /**
         * Scan from the beginning in the current read transaction. A visit can move across a
         * keyset boundary in either direction. Fingerprint the ordered authorized results on both
         * sides, keeping only the requested page. Randomized references never enter the digest.
         */
        private final class VisitPage<T> {
            private final String query;
            private final LocalDate window;
            private final MobileReferences.Keyset boundary;
            private final BiFunction<Visit, String, T> project;
            private final List<T> items = new ArrayList<>(PAGE);
            private boolean pastBoundary;
            private Visit last;
            private boolean more;

            VisitPage(String query, LocalDate window, String cursor, BiFunction<Visit, String, T> project) {
                this.query = query;
                this.window = window;
                this.boundary = MobileReferences.openKeyset(cursor, grant, query, window);
                this.pastBoundary = boundary == null;
                this.project = project;
            }

            void add(Visit visit, String label, MessageDigest digest) {
                // The free-text label may itself contain delimiters.
                String row = visit.id() + "|" + visit.patient() + "|" + visit.start() + "|" + visit.duration()
                        + "|" + visit.status() + "|" + (label == null ? "" : MobileProof.digest(label)) + "\n";
                digest.update(row.getBytes(StandardCharsets.UTF_8));
                if (!pastBoundary) {
                    pastBoundary = visit.id() == boundary.id() && visit.start().toLocalDate().equals(boundary.date())
                            && visit.start().toLocalTime().equals(boundary.start());
                } else if (items.size() < PAGE) {
                    items.add(project.apply(visit, label));
                    last = visit;
                } else {
                    more = true;
                }
            }

            Page<T> finish(MessageDigest digest) {
                String fingerprint = Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest());
                if (!pastBoundary || boundary != null && !MobileProof.matches(fingerprint, boundary.snapshot())) {
                    throw new MobileError(409, "snapshot_changed");
                }
                String next = null;
                if (more) {
                    var position = new MobileReferences.Keyset(last.start().toLocalDate(), last.start().toLocalTime(),
                            last.id(), fingerprint);
                    next = MobileReferences.keysetCursor(grant, query, window, position, keyId);
                }
                return new Page<>(List.copyOf(items), next);
            }
        }
    }

    private static MobileError absent() {
        return new MobileError(404, "not_found");
    }
}
