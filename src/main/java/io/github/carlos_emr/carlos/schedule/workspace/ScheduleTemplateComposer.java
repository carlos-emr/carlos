/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TemplateEventDto;

/**
 * Turns the schedule templates applied to each provider's days into the coloured template strip of
 * the Schedule Workspace (#7452).
 *
 * <p>A template's timecode is one character per equal slice of the day ({@code 1440 / length}
 * minutes from midnight). The template of a provider's day is the one named by the day's schedule row
 * ({@link ScheduleShiftLoader}'s choice), the provider's own before the {@code Public} one of that
 * name, and a day marked unavailable has none: the same reading as the booking services
 * ({@code ScheduleManagerImpl}). The legacy day page joins every matching row without an order and
 * keeps the last, so a name both the provider and {@code Public} use could draw either there. As on
 * the legacy page, a character paints only when a template code with that letter is defined, and the
 * code carries the description, appointment length and booking rule ({@code Yes}, {@code Day},
 * {@code Wk}, {@code Onc}). Adjacent slices with the same code become one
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
    private final ScheduleTemplateDao scheduleTemplateDao;
    private final ScheduleReferenceLoader references;

    /**
     * @param scheduleDateDao     one provider's scheduled day, for a move
     * @param scheduleTemplateDao the templates by provider and name
     * @param references          the template code definitions
     */
    public ScheduleTemplateComposer(ScheduleDateDao scheduleDateDao, ScheduleTemplateDao scheduleTemplateDao,
                                    ScheduleReferenceLoader references) {
        this.scheduleDateDao = scheduleDateDao;
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.references = references;
    }

    /**
     * Reads the timecode of each provider's dates. Each template is read once, however many days
     * use it.
     *
     * @param scheduled   the providers' scheduled days ({@link ScheduleShiftLoader#scheduleDates})
     * @param providerNos the providers
     * @param dates       the dates
     * @return the timecodes found, keyed by provider and date
     */
    public Map<Column, String> timecodes(Map<Column, ScheduleDate> scheduled, List<String> providerNos,
                                         List<LocalDate> dates) {
        Map<Column, String> timecodes = new HashMap<>();
        Map<TemplateKey, Optional<String>> templates = new HashMap<>();
        for (String providerNo : providerNos) {
            for (LocalDate date : dates) {
                Column column = new Column(providerNo, date);
                timecode(providerNo, scheduled.get(column), templates)
                        .ifPresent(timecode -> timecodes.put(column, timecode));
            }
        }
        return timecodes;
    }

    private Optional<String> timecode(String providerNo, ScheduleDate day,
                                      Map<TemplateKey, Optional<String>> templates) {
        if (!ScheduleShiftLoader.available(day) || day.getHour() == null || day.getHour().isEmpty()) {
            return Optional.empty();
        }
        return templates.computeIfAbsent(new TemplateKey(providerNo, day.getHour()), this::storedTimecode)
                .filter(timecode -> !timecode.isEmpty());
    }

    /** The provider's own template before the public one of the same name, even an empty one. */
    private Optional<String> storedTimecode(TemplateKey key) {
        List<ScheduleTemplate> own = scheduleTemplateDao.findByProviderNoAndName(key.providerNo(), key.name());
        List<ScheduleTemplate> found = own.isEmpty() ? scheduleTemplateDao.findByProviderNoAndName(
                ScheduleTemplatePrimaryKey.DODGY_FAKE_PROVIDER_NO_USED_TO_HOLD_PUBLIC_TEMPLATES, key.name()) : own;
        return found.stream().findFirst().map(ScheduleTemplate::getTimecode);
    }

    /**
     * The template codes an appointment would cover, for the booking rules of a move: the letters the
     * strip draws there ({@link #events}), with their definitions read from the database rather than
     * the shared cache ({@link ScheduleReferenceLoader#templateCodeInForce}). Both looks at a move use
     * it: the validator's, so a rule an administrator has relaxed is not refused from a cached copy,
     * and the persister's, under the provider lock, inside the transaction that stores the move.
     *
     * @param providerNo the provider
     * @param stored     the interval, first minute through last
     * @return the defined codes there in time order, each once; empty when the day has no template or
     *         none of the letters is a defined code
     */
    public List<ScheduleReferenceLoader.TemplateCode> codesInForce(String providerNo,
                                                                   ScheduleWallClock.Stored stored) {
        ScheduleDate day = scheduleDateDao.findByProviderNoAndDate(providerNo, ScheduleWallClock.date(stored.date()));
        Optional<String> timecode = timecode(providerNo, day, new HashMap<>());
        if (timecode.isEmpty()) {
            return List.of();
        }
        // Minute by minute, as the strip is drawn: a timecode longer than the day has slices of no
        // minute, which the strip leaves out and no rule applies to.
        Set<Character> letters = new LinkedHashSet<>();
        for (int minute = minute(stored.start()); minute <= minute(stored.end()); minute++) {
            letters.add(timecode.get().charAt(slice(timecode.get(), minute)));
        }
        return letters.stream().map(references::templateCodeInForce).flatMap(Optional::stream).toList();
    }

    /**
     * The site a provider works at on a date, for the site rule of a move. Read from the same row, and at the
     * same two moments, as {@link #codesInForce}.
     *
     * @param providerNo the provider
     * @param date       the date
     * @return the text the schedule setup stored with a working day: a site's name in a multisite clinic, its
     *         placeholder {@code NONE}, or any other reason; {@code null} for a day not worked or without one
     */
    public String siteInForce(String providerNo, LocalDate date) {
        ScheduleDate day = scheduleDateDao.findByProviderNoAndDate(providerNo, ScheduleWallClock.date(date));
        if (!ScheduleShiftLoader.available(day) || day.getReason() == null || day.getReason().isBlank()) {
            return null;
        }
        return day.getReason().trim();
    }

    /**
     * The slice that holds a minute: the same slicing as the strip drawn by {@link #events}, so the
     * rule checked is the one shown. That is the last slice whose drawn start
     * ({@code i * 1440 / length}, rounded down) is at or before the minute. For a length that divides
     * the day this is {@code minute * length / 1440}; for any other length that formula would read
     * the previous slice at the first minute of each slice. Always below the length.
     */
    private static int slice(String timecode, int minute) {
        return ((minute + 1) * timecode.length() - 1) / MINUTES_PER_DAY;
    }

    private static int minute(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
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
     * The slot length of the one time axis every column shares: the provider's {@code everyMin}, or
     * under {@code receptionist_alt_view} the template period, the finest across the visible columns.
     * Each column's own slots are {@link #columnSlotMinutes}.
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

    /**
     * One column's own slot length on one date: the provider's {@code everyMin}, the same for every
     * column, or under {@code receptionist_alt_view} the period of that column's template, as each
     * provider's column of the legacy day sheet has its own rows and times. A doctor with 10-minute
     * slots and one with 15-minute slots side by side each keep theirs.
     *
     * @param settings the caller's settings
     * @param timecode the column's timecode, or {@code null} without a template (15 minutes, as on the
     *                 legacy page)
     * @return the slot length in minutes, at least 1
     */
    public int columnSlotMinutes(ScheduleWorkspaceSettings settings, String timecode) {
        if (!settings.receptionistAltView()) {
            return settings.everyMin();
        }
        int length = timecode == null || timecode.isEmpty() ? DEFAULT_TIMECODE_LENGTH : timecode.length();
        return Math.max(1, MINUTES_PER_DAY / length);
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

    /** A template as a scheduled day names it. */
    private record TemplateKey(String providerNo, String name) {
    }
}
