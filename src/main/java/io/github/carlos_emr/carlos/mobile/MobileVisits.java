/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;

import java.time.DateTimeException;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsAppointmentSourceContract;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Only explicitly mapped clinic codes are eligible. Never expose editable descriptions. */
final class MobileVisits {
    private static final String EXCLUDE = "exclude";
    private static final Set<String> EXCLUDED = Set.of("C", "D", "N");
    private static final Map<String, List<String>> LABELS = Map.of(
            "booked", List.of("Booked", "Planifié"),
            "arrived", List.of("Arrived", "Arrivé"),
            "in_progress", List.of("In progress", "En cours"),
            "completed", List.of("Completed", "Terminé"));

    record Status(String code, String label) {}
    record Visit(int id, int patient, OffsetDateTime start, long duration, String status) {}
    static final Comparator<Visit> ORDER = Comparator.comparing((Visit v) -> v.start().toInstant())
            .thenComparingInt(Visit::id);
    private final Map<String, String> mapped;
    private final Map<String, Boolean> active = new HashMap<>();

    MobileVisits(String mapping, List<AppointmentStatus> catalogue) {
        mapped = parse(mapping);
        for (var row : catalogue) {
            String code = row.getStatus();
            if (code == null || code.isEmpty() || active.putIfAbsent(code, row.getActive() == 1) != null) {
                throw unavailable();
            }
        }
        if (active.keySet().stream().noneMatch(code -> mapped.containsKey(code.substring(0, 1)))) throw unavailable();
    }

    static boolean validMapping(String mapping) {
        try {
            parse(mapping);
            return true;
        } catch (MobileError invalid) {
            return false;
        }
    }

    private static Map<String, String> parse(String mapping) {
        Map<String, String> result = new HashMap<>();
        for (String item : mapping.split(",", -1)) {
            String[] pair = item.split(":", -1);
            if (pair.length != 2 || pair[0].length() != 1 || pair[0].isBlank()
                    || !(EXCLUDE.equals(pair[1]) || LABELS.containsKey(pair[1]))
                    || EXCLUDED.contains(pair[0]) && !EXCLUDE.equals(pair[1])
                    || result.putIfAbsent(pair[0], pair[1]) != null) throw unavailable();
        }
        return result;
    }

    List<Status> legend(Locale locale) {
        int language = "fr".equals(locale.getLanguage()) ? 1 : 0;
        return active.entrySet().stream().filter(e -> Boolean.TRUE.equals(e.getValue()))
                .map(e -> mapped.get(e.getKey().substring(0, 1)))
                .filter(label -> label != null && LABELS.containsKey(label)).distinct().sorted()
                .map(code -> new Status(code, LABELS.get(code).get(language))).toList();
    }

    boolean excluded(String status, boolean historical) {
        if (status == null || status.isEmpty()) return false;
        String code = status.substring(0, 1);
        return EXCLUDED.contains(code) || EXCLUDE.equals(mapped.get(code))
                || !historical && Boolean.FALSE.equals(active.getOrDefault(status, active.get(code)));
    }

    String resolve(String status, boolean historical) {
        if (status == null || status.isEmpty()) throw unavailable();
        String code = status.substring(0, 1);
        if (excluded(status, historical)) return null;
        String result = mapped.get(code);
        if (result == null || !active.containsKey(status) && !active.containsKey(code)) throw unavailable();
        return result;
    }

    private static MobileError unavailable() {
        return new MobileError(503, "status_mapping_unavailable");
    }

    private static LocalDate day(String value) {
        if (value == null || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new MobileError(503, "invalid_visit_date");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException invalid) {
            throw new MobileError(503, "invalid_visit_date");
        }
    }

    private static LocalTime time(String value) {
        if (value == null || !value.matches("[0-9]{2}:[0-9]{2}:[0-9]{2}([.]0{1,9})?")) {
            throw new MobileError(503, "invalid_visit_time");
        }
        try {
            return LocalTime.parse(value);
        } catch (DateTimeException invalid) {
            throw new MobileError(503, "invalid_visit_time");
        }
    }

    static Visit project(VisitRow appointment, ZoneId zone, String status) {
        LocalDate day = day(appointment.date());
        LocalTime start = time(appointment.start());
        LocalTime end = time(appointment.end());
        int minutes = CdsAppointmentSourceContract.minutes(start, end, !appointment.exclusiveEnd());
        var from = atClinic(day.atTime(start), zone);
        var until = atClinic((end.isBefore(start) ? day.plusDays(1) : day).atTime(end), zone);
        // Use the stored end for gap/fold validation. The native last minute may precede a DST gap.
        long duration = minutes + (from.getOffset().getTotalSeconds() - until.getOffset().getTotalSeconds()) / 60L;
        if (minutes <= 0 || duration <= 0 || appointment.id() == null) throw new MobileError(503, "invalid_visit_time");
        return new Visit(appointment.id(), appointment.patient(), from, duration, status);
    }

    private static OffsetDateTime atClinic(LocalDateTime time, ZoneId zone) {
        // The source stores a wall time without a fold indicator. Use the first occurrence in autumn.
        var offsets = zone.getRules().getValidOffsets(time);
        if (offsets.isEmpty()) throw new MobileError(503, "invalid_visit_time");
        return time.atOffset(offsets.getFirst());
    }

    static String birth(DemographicHeaderDTO patient) {
        String year = patient.getYearOfBirth();
        String month = patient.getMonthOfBirth();
        String day = patient.getDateOfBirth();
        try {
            if (missing(year)) return null;
            if (!year.matches("[0-9]{4}")) throw new MobileError(503, "invalid_birth_date");
            if (!missing(month) && !month.matches("[0-9]{1,2}") || !missing(day) && !day.matches("[0-9]{1,2}")) {
                throw new MobileError(503, "invalid_birth_date");
            }
            if (missing(month)) return year;
            Year y = Year.parse(year);
            YearMonth ym = y.atMonth(Integer.parseInt(month));
            return missing(day) ? ym.toString() : ym.atDay(Integer.parseInt(day)).toString();
        } catch (DateTimeException | NumberFormatException error) {
            throw new MobileError(503, "invalid_birth_date");
        }
    }

    private static boolean missing(String value) {
        return value == null || value.isBlank() || value.matches("0+");
    }
    /** A historical start and status do not imply that a duration was recorded. */
    static Visit history(VisitRow appointment, ZoneId zone, String status) {
        if (appointment.id() == null) throw new MobileError(503, "invalid_appointment");
        var start = day(appointment.date()).atTime(time(appointment.start()));
        return new Visit(appointment.id(), appointment.patient(), atClinic(start, zone), 0, status);
    }

}
