/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Only explicitly mapped clinic codes are eligible. Never expose editable descriptions. */
final class MobileVisits {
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
    private final Map<String, String> mapped = new HashMap<>();
    private final Map<String, Boolean> active = new HashMap<>();

    MobileVisits(String mapping, List<AppointmentStatus> catalogue) {
        for (String item : mapping.split(",", -1)) {
            String[] pair = item.split(":", -1);
            if (pair.length != 2 || pair[0].length() != 1
                    || !("exclude".equals(pair[1]) || LABELS.containsKey(pair[1]))
                    || EXCLUDED.contains(pair[0]) && !"exclude".equals(pair[1])
                    || mapped.putIfAbsent(pair[0], pair[1]) != null) throw unavailable();
        }
        for (var row : catalogue) {
            String code = row.getStatus();
            if (code == null || code.isEmpty() || active.putIfAbsent(code, row.getActive() == 1) != null) {
                throw unavailable();
            }
        }
        if (mapped.keySet().stream().noneMatch(active::containsKey)) throw unavailable();
    }

    List<Status> legend(Locale locale) {
        int language = "fr".equals(locale.getLanguage()) ? 1 : 0;
        return mapped.entrySet().stream().filter(e -> Boolean.TRUE.equals(active.get(e.getKey())))
                .map(Map.Entry::getValue).filter(LABELS::containsKey).distinct().sorted()
                .map(code -> new Status(code, LABELS.get(code).get(language))).toList();
    }

    boolean excluded(String status, boolean historical) {
        if (status == null || status.isEmpty()) return false;
        String code = status.substring(0, 1);
        return EXCLUDED.contains(code) || "exclude".equals(mapped.get(code))
                || !historical && Boolean.FALSE.equals(active.get(code));
    }

    String resolve(String status, boolean historical) {
        if (status == null || status.isEmpty()) throw unavailable();
        String code = status.substring(0, 1);
        if (excluded(status, historical)) return null;
        String result = mapped.get(code);
        if (result == null || !active.containsKey(code)) throw unavailable();
        return result;
    }

    private static MobileError unavailable() {
        return new MobileError(503, "status_mapping_unavailable");
    }

    static LocalDate day(Date value, ZoneId zone) {
        if (value == null) throw new MobileError(503, "invalid_visit_date");
        return value instanceof java.sql.Date date ? date.toLocalDate() : value.toInstant().atZone(zone).toLocalDate();
    }

    private static LocalTime time(Date value, ZoneId zone) {
        if (value == null) throw new MobileError(503, "invalid_visit_time");
        return value instanceof java.sql.Time time ? time.toLocalTime() : value.toInstant().atZone(zone).toLocalTime();
    }

    static Visit project(Appointment appointment, ZoneId zone, String status) {
        LocalDate day = day(appointment.getAppointmentDate(), zone);
        LocalDateTime start = day.atTime(time(appointment.getStartTime(), zone));
        LocalDateTime end = day.atTime(time(appointment.getEndTime(), zone));
        if (end.isBefore(start)) end = end.plusDays(1);
        var from = atClinic(start, zone);
        long duration = Duration.between(from, atClinic(end, zone)).toMinutes();
        if (duration <= 0 || appointment.getId() == null) throw new MobileError(503, "invalid_visit_time");
        return new Visit(appointment.getId(), appointment.getDemographicNo(), from, duration, status);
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
            Year y = Year.parse(year);
            if (missing(month)) return y.toString();
            YearMonth ym = y.atMonth(Integer.parseInt(month));
            return missing(day) ? ym.toString() : ym.atDay(Integer.parseInt(day)).toString();
        } catch (DateTimeException | NumberFormatException error) {
            throw new MobileError(503, "invalid_birth_date");
        }
    }

    private static boolean missing(String value) {
        return value == null || value.isBlank() || value.matches("0+");
    }
}
