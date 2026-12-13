/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileVisits.Visit;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Adapts existing clinical reads within a single database snapshot. Never serialize entities or chart DTOs. */
@Service("mobileClinical")
public class MobileClinicalService {
    private static final int PAGE = 25;
    private static final int BATCH = 100;
    private static final int MAX_SCAN = 5000;
    private final ScheduleManager schedule;
    private final AppointmentManager appointments;
    private final DemographicManager patients;
    private final SecurityInfoManager policy;
    private final TransactionTemplate snapshot;
    private final DemographicMergedDao merged;
    private final MobileSettings settings;
    // Only shared dependency failures affect discovery. Expire the signal even if clients
    // wait for features to recover before attempting another clinical request.
    private volatile Instant unavailableUntil = Instant.EPOCH;

    /** Uses the existing schedule, appointment, chart and access services with clinic-specific mappings. */
    public MobileClinicalService(ScheduleManager schedule, AppointmentManager appointments, DemographicManager patients,
                          SecurityInfoManager policy, PlatformTransactionManager transactions,
                          DemographicMergedDao merged, MobileSettings settings) {
        this.schedule = schedule;
        this.appointments = appointments;
        this.patients = patients;
        this.policy = policy;
        snapshot = new TransactionTemplate(transactions);
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.merged = merged;
        this.settings = settings;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Scheduled(String appointmentRef, String start, long durationMinutes, String status, String patientLabel) {}
    record History(String start, String status) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Card(String patientRef, String name, String birthDate, String secondaryIdentifier) {}
    record Page<T>(List<T> items, String nextCursor) {}
    // This wrapper never leaves the service. Only authorized, single-chart reads
    // carry a demographic ID to the independent audit transaction.
    private record ReadResult(Object body, String demographic, LocalDate clinicDay) {}

    /**
     * Returns the enabled subset of the supplied scopes in registration order. A storage or audit
     * outage hides clinical features for up to 30 seconds or until a successful audited clinical read.
     */
    public List<String> features(MobileSettings.Config config, Set<String> scopes) {
        boolean clinical = config.clinical() && settings.mappingConfigured() && !Instant.now().isBefore(unavailableUntil);
        return MobileSettings.SCOPES.stream().filter(scopes::contains)
                .filter(scope -> clinical || scope.equals("profile.read")).toList();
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
            if (result == null) throw new MobileError(503, "storage_unavailable");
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
        } catch (org.springframework.dao.DataAccessException | TransactionException error) {
            unavailableUntil = Instant.now().plusSeconds(30);
            audit(access, operation, ref, "storage_unavailable");
            throw error;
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
        }
        var query = new Query(access, config.zone(), codes);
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
                    MobileProof.digest(access.grant().getId() + ":" + (ref == null ? operation : ref)), demographic,
                    "login=" + actor.getLoggedInSecurity().getId() + " facility=" + actor.getCurrentFacility().getId()
                            + (clinicDay == null ? "" : " date=" + clinicDay));
        } catch (RuntimeException failure) {
            // This includes audits of rejected reads from the exception handlers above.
            unavailableUntil = Instant.now().plusSeconds(30);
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

        Query(MobileGrantsService.Access access, ZoneId zone, MobileVisits codes) {
            this.access = access;
            actor = access.actor();
            grant = access.grant().getId();
            this.zone = zone;
            today = LocalDate.now(zone);
            this.codes = codes;
        }

        private boolean named() {
            return access.scopes().contains("patient.basic.read")
                    && policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null);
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

        private boolean inRange(LocalDate day) {
            return !day.isBefore(today.minusDays(7)) && !day.isAfter(today.plusDays(7));
        }

        ReadResult schedule(String date, String cursor) {
            if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new MobileError(400, "invalid_date");
            LocalDate day;
            try {
                day = LocalDate.parse(date);
            } catch (DateTimeParseException badDate) {
                throw new MobileError(400, "invalid_date");
            }
            if (!inRange(day)) throw new MobileError(400, "invalid_date");
            List<VisitRow> source;
            try {
                source = schedule.getOwnDay(actor, Date.valueOf(day), MAX_SCAN);
            } catch (org.springframework.dao.IncorrectResultSizeDataAccessException tooMany) {
                throw new MobileError(503, "schedule_unavailable");
            }
            if (source == null || source.size() > MAX_SCAN) throw new MobileError(503, "schedule_unavailable");
            var visits = new ArrayList<Visit>();
            var candidates = new HashSet<Integer>();
            for (var row : source) {
                if (row == null) throw new MobileError(503, "invalid_appointment");
                if (row.patient() != null && row.patient() > 0) candidates.add(row.patient());
            }
            var hidden = merged.findCurrentMergedIds(candidates);
            var visible = new HashSet<Integer>();
            for (var row : source) {
                if (row.patient() == null || hidden.contains(row.patient())) continue;
                var visit = eligible(row, false);
                if (visit == null) continue;
                if (!day.equals(visit.start().toLocalDate())) throw new MobileError(503, "invalid_visit_date");
                visits.add(visit);
                visible.add(visit.patient());
            }
            visits.sort(MobileVisits.ORDER);
            Set<Integer> ids = !visible.isEmpty() && named()
                    ? policy.getReadableDemographicIds(actor, visible) : Set.of();
            Map<Integer, String> names;
            try {
                names = ids.isEmpty() ? Map.of() : patients.getReadablePatientLabels(actor, ids);
            } catch (UnsupportedOperationException unsupported) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            if (names == null || !names.keySet().equals(ids) || names.values().stream().anyMatch(v -> v == null || v.isBlank())) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            var entries = page(visits, grant, date, names, cursor, day, v -> new Scheduled(
                    MobileReferences.reference("visit", grant, v.id(), v.patient()), v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    v.duration(), v.status(), names.get(v.patient())));
            return new ReadResult(entries, null, day);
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
                var card = new Card(MobileReferences.reference("patient", grant, visit.id(), patient), header.getFormattedName(),
                        MobileVisits.birth(header), settings.chartNumberApproved() ? header.getChartNo() : null);
                return new ReadResult(card, Integer.toString(patient), null);
            }
            var visits = new ArrayList<Visit>();
            LocalDate start = today.minusMonths(12);
            for (int offset = 0; ; offset += BATCH) {
                var batch = appointments.getOwnHistory(actor, patient, Date.valueOf(start), Date.valueOf(today), offset, BATCH);
                if (batch == null || batch.size() > BATCH || batch.size() + offset > MAX_SCAN) {
                    throw new MobileError(503, "history_unavailable");
                }
                for (var row : batch) {
                    if (row == null || !Integer.valueOf(patient).equals(row.patient())) throw new MobileError(503, "history_unavailable");
                    var entry = eligible(row, true);
                    if (entry != null) {
                        LocalDate date = entry.start().toLocalDate();
                        if (date.isBefore(start) || date.isAfter(today)) throw new MobileError(503, "invalid_visit_date");
                        visits.add(entry);
                    }
                }
                if (batch.size() < BATCH) break;
            }
            visits.sort(MobileVisits.ORDER.reversed());
            var entries = page(visits, grant, ref, Map.of(), cursor, today,
                    v -> new History(v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), v.status()));
            return new ReadResult(entries, Integer.toString(patient), null);
        }
    }

    private static MobileError absent() {
        return new MobileError(404, "not_found");
    }

    static <T> Page<T> page(List<Visit> rows, String grant, String query, Map<Integer, String> labels,
                            String cursor, LocalDate window, Function<Visit, T> transform) {
        StringBuilder snapshot = new StringBuilder().append(window).append('|');
        for (Visit row : rows) {
            snapshot.append(row.id()).append('/').append(row.patient()).append('/').append(row.start())
                    .append('/').append(row.duration()).append('/').append(row.status()).append('/')
                    .append(MobileProof.digest(labels.getOrDefault(row.patient(), ""))).append('|');
        }
        String hash = MobileProof.digest(snapshot.toString());
        int start = MobileReferences.offset(cursor, grant, query, hash);
        if (start > rows.size()) throw new MobileError(409, "snapshot_changed");
        int end = Math.min(rows.size(), start + PAGE);
        String next = end < rows.size() ? MobileReferences.cursor(grant, query, hash, end) : null;
        return new Page<>(rows.subList(start, end).stream().map(transform).toList(), next);
    }
}
