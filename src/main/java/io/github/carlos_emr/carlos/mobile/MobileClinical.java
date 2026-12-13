/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileVisits.Visit;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Adapts existing clinical reads within a single database snapshot. Never serialize entities or chart DTOs. */
@Service
public class MobileClinical {
    private static final int PAGE = 25;
    private static final int BATCH = 100;
    private static final int MAX_SCAN = 5000;
    private final ScheduleManager schedule;
    private final AppointmentManager appointments;
    private final DemographicManager patients;
    private final SecurityInfoManager policy;
    private final ProgramDao programs;
    private final DemographicMergedDao merged;
    private final MobileSettings settings;
    // Only shared dependency failures affect discovery. Expire the signal even if clients
    // wait for features to recover before attempting another clinical request.
    private volatile Instant unavailableUntil = Instant.EPOCH;

    /** Uses the existing schedule, appointment, chart and access services with clinic-specific mappings. */
    public MobileClinical(ScheduleManager schedule, AppointmentManager appointments, DemographicManager patients,
                          SecurityInfoManager policy, ProgramDao programs, DemographicMergedDao merged, MobileSettings settings) {
        this.schedule = schedule;
        this.appointments = appointments;
        this.patients = patients;
        this.policy = policy;
        this.programs = programs;
        this.merged = merged;
        this.settings = settings;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Scheduled(String appointmentRef, String start, long durationMinutes, String status, String patientLabel) {}
    record History(String start, String status) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Card(String patientRef, String name, String birthDate, String secondaryIdentifier) {}
    record Page<T>(List<T> items, String nextCursor) {}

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
    @Transactional(readOnly = true)
    public Object read(MobileGrants.Access access, MobileSettings.Config config, String operation, String ref,
                       Map<String, String> parameters, Locale locale) {
        try {
            if (!access.scopes().contains("schedule.read")
                    || ref != null && !access.scopes().contains("patient.basic.read")
                    || "history".equals(operation) && !access.scopes().contains("appointment.history.read")) {
                throw new MobileError(403, "insufficient_scope");
            }
            if (!config.clinical()) throw new MobileError(503, "clinical_suspended");
            if (!settings.mappingConfigured()) throw new MobileError(503, "clinic_mapping_unavailable");
            var codes = new MobileVisits(settings.statuses(), schedule.getStatusCatalogue(access.actor(), true));
            var query = new Query(access, config.zone(), codes);
            Object result = switch (operation) {
                case "statuses" -> Map.of("items", codes.legend(locale));
                case "schedule" -> query.schedule(parameters.get("date"), parameters.get("cursor"));
                case "card" -> query.linked(ref, false, null);
                case "history" -> query.linked(ref, true, parameters.get("cursor"));
                default -> throw new MobileError(404, "not_found");
            };
            audit(access, operation, ref, "authorized");
            unavailableUntil = Instant.EPOCH;
            return result;
        } catch (MobileError error) {
            if (!"audit_unavailable".equals(error.code)) {
                audit(access, operation, ref, error.code);
            }
            throw error;
        } catch (jakarta.ws.rs.ForbiddenException denied) {
            audit(access, operation, ref, "forbidden");
            throw new MobileError(403, "forbidden");
        } catch (org.springframework.dao.DataAccessException error) {
            unavailableUntil = Instant.now().plusSeconds(30);
            audit(access, operation, ref, "storage_unavailable");
            throw error;
        }
    }

    void audit(MobileGrants.Access access, String operation, String ref, String result) {
        var actor = access.actor();
        try {
            LogAction.addLogStrictInNewTransaction(actor, "Mobile." + operation, result,
                    MobileProof.digest(access.grant().getId() + ":" + (ref == null ? operation : ref)), null,
                    "login=" + actor.getLoggedInSecurity().getId() + " facility=" + actor.getCurrentFacility().getId());
        } catch (RuntimeException failure) {
            // This includes audits of rejected reads from the exception handlers above.
            unavailableUntil = Instant.now().plusSeconds(30);
            throw new MobileError(503, "audit_unavailable");
        }
    }

    /** Caches only for this request. Membership is not a booking location. */
    private final class Query {
        private final MobileGrants.Access access;
        private final LoggedInInfo actor;
        private final String grant;
        private final ZoneId zone;
        private final LocalDate today;
        private final MobileVisits codes;
        private final Map<Integer, Integer> facilities = new HashMap<>();
        private final Map<Integer, Boolean> permitted = new HashMap<>();

        Query(MobileGrants.Access access, ZoneId zone, MobileVisits codes) {
            this.access = access;
            actor = access.actor();
            grant = access.grant().getId();
            this.zone = zone;
            today = LocalDate.now(zone);
            this.codes = codes;
        }

        private int facility(int programId) {
            var program = programId > 0 ? programs.getProgram(programId) : null;
            if (program == null || program.getFacilityId() == null || program.getFacilityId() <= 0) {
                throw new MobileError(503, "facility_mapping_unavailable");
            }
            return program.getFacilityId();
        }

        private boolean visible(int patient) {
            return AppointmentPatientAccess.canReadStrict(actor, policy, patient)
                    && merged.findCurrentByDemographicNo(patient).isEmpty();
        }

        private boolean named(int patient) {
            return access.scopes().contains("patient.basic.read")
                    && policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null)
                    && policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", Integer.toString(patient));
        }

        private Visit eligible(Appointment row, boolean historical) {
            if (row == null) throw new MobileError(503, "invalid_appointment");
            int patient = row.getDemographicNo();
            if (patient <= 0 || !actor.getLoggedInProviderNo().equals(row.getProviderNo())
                    || !permitted.computeIfAbsent(patient, this::visible)) return null;
            if (codes.excluded(row.getStatus(), historical)) return null;
            if (!facilities.computeIfAbsent(row.getProgramId(), this::facility).equals(actor.getCurrentFacility().getId())) {
                return null;
            }
            String status = codes.resolve(row.getStatus(), historical);
            return status == null ? null : MobileVisits.project(row, zone, status);
        }

        private boolean inRange(LocalDate day) {
            return !day.isBefore(today.minusDays(7)) && !day.isAfter(today.plusDays(7));
        }

        Page<Scheduled> schedule(String date, String cursor) {
            if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new MobileError(400, "invalid_date");
            LocalDate day;
            try {
                day = LocalDate.parse(date);
            } catch (DateTimeParseException badDate) {
                throw new MobileError(400, "invalid_date");
            }
            if (!inRange(day)) throw new MobileError(400, "invalid_date");
            var source = schedule.getDayAppointments(actor, actor.getLoggedInProviderNo(), Date.valueOf(day));
            if (source == null || source.size() > MAX_SCAN) throw new MobileError(503, "schedule_unavailable");
            var visits = new ArrayList<Visit>();
            var ids = new HashSet<Integer>();
            for (var row : source) {
                var visit = eligible(row, false);
                if (visit == null) continue;
                if (!day.equals(visit.start().toLocalDate())) throw new MobileError(503, "invalid_visit_date");
                visits.add(visit);
                if (named(visit.patient())) ids.add(visit.patient());
            }
            visits.sort(MobileVisits.ORDER);
            Map<Integer, String> names = ids.isEmpty() ? Map.of() : patients.getReadableDemographicFormattedNames(actor, ids);
            if (!names.keySet().containsAll(ids) || names.values().stream().anyMatch(v -> v == null || v.isBlank())) {
                throw new MobileError(503, "patient_lookup_unavailable");
            }
            return page(visits, grant, date, names, cursor, v -> new Scheduled(
                    MobileReferences.reference("visit", grant, v.id(), v.patient()), v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    v.duration(), v.status(), names.get(v.patient())));
        }

        Object linked(String ref, boolean history, String cursor) {
            var link = MobileReferences.visit(history ? "patient" : "visit", grant, ref);
            int patient = link.patient();
            if (!permitted.computeIfAbsent(patient, this::visible) || !named(patient)) throw absent();
            Appointment source;
            try {
                source = appointments.getAppointment(actor, link.visit());
            } catch (jakarta.ws.rs.ForbiddenException | jakarta.ws.rs.BadRequestException hidden) {
                throw absent();
            }
            if (source == null || source.getDemographicNo() != patient) throw absent();
            Visit visit = eligible(source, false);
            if (visit == null || !inRange(visit.start().toLocalDate())) throw absent();
            var header = patients.getDemographicHeader(actor, patient);
            if (header == null || !Integer.valueOf(patient).equals(header.getDemographicNo())
                    || "DE".equals(header.getPatientStatus())) throw absent();
            if (!history) {
                return new Card(MobileReferences.reference("patient", grant, visit.id(), patient), header.getFormattedName(),
                        MobileVisits.birth(header), settings.chartNumberApproved() ? header.getChartNo() : null);
            }
            var visits = new ArrayList<Visit>();
            LocalDate start = today.minusMonths(12);
            for (int offset = 0; ; offset += BATCH) {
                var batch = appointments.getOwnHistory(actor, patient, Date.valueOf(start), Date.valueOf(today), offset, BATCH);
                if (batch == null || batch.size() > BATCH || batch.size() + offset > MAX_SCAN) {
                    throw new MobileError(503, "history_unavailable");
                }
                for (var row : batch) {
                    if (row == null || row.getDemographicNo() != patient) throw new MobileError(503, "history_unavailable");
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
            return page(visits, grant, ref + today, Map.of(), cursor, v -> new History(v.start().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), v.status()));
        }
    }

    private static MobileError absent() {
        return new MobileError(404, "not_found");
    }

    static <T> Page<T> page(List<Visit> rows, String grant, String query, Map<Integer, String> labels,
                            String cursor, Function<Visit, T> transform) {
        StringBuilder snapshot = new StringBuilder();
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
