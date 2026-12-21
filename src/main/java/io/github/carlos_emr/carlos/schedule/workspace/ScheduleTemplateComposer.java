/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TemplateEventDto;

/**
 * Turns the schedule templates applied to each provider's days into the coloured template strip of
 * the Schedule Workspace (#7452).
 *
 * <p>A template's timecode is one character per equal slice of the day ({@code 1440 / length}
 * minutes from midnight). As on the legacy day page, the template of a provider's day is the last
 * row the template query returns, a character paints only when a template code with that letter is
 * defined, and the code carries the description, appointment length and booking rule
 * ({@code Yes}, {@code Day}, {@code Wk}, {@code Onc}). Adjacent slices with the same code become one
 * interval, so a morning of 15-minute {@code 1} slices is one background event, not sixteen.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleTemplateComposer {

    private static final int MINUTES_PER_DAY = 24 * 60;
    /** The legacy page's slot length for a provider with no template under {@code receptionist_alt_view}. */
    private static final int DEFAULT_TIMECODE_LENGTH = 4 * 24;

    private final ScheduleDateDao scheduleDateDao;
    private final ScheduleReferenceLoader references;

    public ScheduleTemplateComposer(ScheduleDateDao scheduleDateDao, ScheduleReferenceLoader references) {
        this.scheduleDateDao = scheduleDateDao;
        this.references = references;
    }

    /**
     * Reads the timecode of each provider's dates.
     *
     * @param providerNos the providers
     * @param dates       the dates
     * @return the timecodes found, keyed by provider and date
     */
    public Map<Column, String> timecodes(List<String> providerNos, List<LocalDate> dates) {
        Map<Column, String> timecodes = new java.util.HashMap<>();
        for (String providerNo : providerNos) {
            for (LocalDate date : dates) {
                String timecode = null;
                List<Object[]> rows = scheduleDateDao.search_appttimecode(ScheduleWallClock.date(date), providerNo);
                if (rows != null) {
                    for (Object[] row : rows) {
                        timecode = ((ScheduleTemplate) row[0]).getTimecode();
                    }
                }
                if (timecode != null && !timecode.isEmpty()) {
                    timecodes.put(new Column(providerNo, date), timecode);
                }
            }
        }
        return timecodes;
    }

    /**
     * The template code that covers one minute of a provider's day, for the booking rules of a move,
     * from the shared code cache: the first look, before any lock is taken.
     *
     * @param providerNo the provider
     * @param date       the date
     * @param time       the minute
     * @return the defined code there, or empty when the day has no template or the letter is not a
     *         defined code
     */
    public java.util.Optional<ScheduleReferenceLoader.TemplateCode> codeAt(String providerNo, LocalDate date,
                                                                          LocalTime time) {
        return letterAt(providerNo, date, time).flatMap(letter ->
                java.util.Optional.ofNullable(references.templateCodes().get(letter)));
    }

    /**
     * The same code as {@link #codeAt}, with its definition read from the database rather than the
     * shared cache ({@link ScheduleReferenceLoader#templateCodeInForce}): the rule a move decides on
     * under the provider lock, inside the transaction that stores it.
     *
     * @param providerNo the provider
     * @param date       the date
     * @param time       the minute
     * @return the defined code there, or empty when the day has no template or the letter is not a
     *         defined code
     */
    public java.util.Optional<ScheduleReferenceLoader.TemplateCode> codeInForceAt(String providerNo, LocalDate date,
                                                                                 LocalTime time) {
        return letterAt(providerNo, date, time).flatMap(references::templateCodeInForce);
    }

    private java.util.Optional<Character> letterAt(String providerNo, LocalDate date, LocalTime time) {
        String timecode = timecodes(List.of(providerNo), List.of(date)).get(new Column(providerNo, date));
        if (timecode == null || timecode.isEmpty()) {
            return java.util.Optional.empty();
        }
        // The same slicing as the strip drawn by events(), so the rule checked is the one shown:
        // the last slice whose drawn start (i * 1440 / length, rounded down) is at or before the
        // minute. For a length that divides the day this is minute * length / 1440; for any other
        // length that formula would read the previous slice at the first minute of each slice.
        int minute = time.getHour() * 60 + time.getMinute();
        int index = ((minute + 1) * timecode.length() - 1) / MINUTES_PER_DAY;
        if (index >= timecode.length()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(timecode.charAt(index));
    }

    /**
     * The template strip of every provider's dates.
     *
     * @param timecodes the timecodes from {@link #timecodes}
     * @param today     the clinic's current date, for the same-day and same-week booking rules
     * @return the background events, in provider then date then time order of the input
     */
    public List<TemplateEventDto> events(Map<Column, String> timecodes, LocalDate today) {
        Map<Character, ScheduleReferenceLoader.TemplateCode> codes = references.templateCodes();
        List<TemplateEventDto> events = new ArrayList<>();
        timecodes.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(Column::providerNo)
                        .thenComparing(Column::date)))
                .forEach(entry -> addColumn(events, entry.getKey(), entry.getValue(), codes, today));
        return events;
    }

    /**
     * The slot length of the day sheet: the provider's {@code everyMin}, or under
     * {@code receptionist_alt_view} the template period, the finest across the visible columns.
     *
     * @param settings  the caller's settings
     * @param timecodes the visible columns' timecodes
     * @param columns   how many columns are visible (a column without a template counts as 15
     *                  minutes, as on the legacy page)
     * @return the slot length in minutes, at least 1
     */
    public int slotMinutes(ScheduleWorkspaceSettings settings, Map<Column, String> timecodes, int columns) {
        if (!settings.receptionistAltView()) {
            return settings.everyMin();
        }
        int finest = Integer.MAX_VALUE;
        for (String timecode : timecodes.values()) {
            finest = Math.min(finest, Math.max(1, MINUTES_PER_DAY / timecode.length()));
        }
        if (timecodes.size() < columns || finest == Integer.MAX_VALUE) {
            finest = Math.min(finest, MINUTES_PER_DAY / DEFAULT_TIMECODE_LENGTH);
        }
        return finest;
    }

    private static void addColumn(List<TemplateEventDto> events, Column column, String timecode,
                                  Map<Character, ScheduleReferenceLoader.TemplateCode> codes, LocalDate today) {
        int length = timecode.length();
        boolean allowDay = column.date().equals(today);
        boolean allowWeek = column.date().isBefore(today.plusDays(7));
        int i = 0;
        while (i < length) {
            char letter = timecode.charAt(i);
            int run = i + 1;
            while (run < length && timecode.charAt(run) == letter) {
                run++;
            }
            ScheduleReferenceLoader.TemplateCode code = codes.get(letter);
            int startMinute = i * MINUTES_PER_DAY / length;
            int endMinute = run * MINUTES_PER_DAY / length;
            // A timecode longer than the day has slots shorter than a minute; a run that rounds to
            // no time at all draws nothing rather than an empty interval.
            if (code != null && endMinute > startMinute) {
                events.add(new TemplateEventDto(column.providerNo(),
                        ScheduleWallClock.iso(column.date().atTime(time(startMinute))),
                        ScheduleWallClock.iso(endMinute >= MINUTES_PER_DAY
                                ? column.date().plusDays(1).atStartOfDay()
                                : column.date().atTime(time(endMinute))),
                        String.valueOf(letter), code.description(), code.colour(), code.confirm(),
                        code.duration(), allowDay, allowWeek, Math.max(1, MINUTES_PER_DAY / length)));
            }
            i = run;
        }
    }

    private static LocalTime time(int minuteOfDay) {
        return LocalTime.of(minuteOfDay / 60, minuteOfDay % 60);
    }

    /**
     * A provider's date.
     *
     * @param providerNo the provider
     * @param date       the date
     */
    public record Column(String providerNo, LocalDate date) {
    }
}
