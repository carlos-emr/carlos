/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.HolidayDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ShiftEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleTemplateComposer.Column;

/**
 * Reads the providers' scheduled days and the clinic holidays of a Schedule Workspace range
 * (#7452), one query each.
 *
 * <p>A provider's day is the active schedule row ({@code status 'A'}) of highest priority, then
 * highest id, as {@code ScheduleDateDao.findByProviderNoAndDate} picks it for the legacy day page.
 * The day sheet uses it to hide providers who are not working ({@code viewall=0}); the month view
 * shows it as the provider's shift.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleShiftLoader {

    private static final Comparator<ScheduleDate> PRECEDENCE = Comparator
            .comparing((ScheduleDate date) -> date.getPriority())
            .thenComparing(ScheduleDate::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final ScheduleDateDao scheduleDateDao;
    private final ScheduleHolidayDao scheduleHolidayDao;

    /**
     * @param scheduleDateDao    the days providers work, and the template of each
     * @param scheduleHolidayDao the clinic's holidays
     */
    public ScheduleShiftLoader(ScheduleDateDao scheduleDateDao, ScheduleHolidayDao scheduleHolidayDao) {
        this.scheduleDateDao = scheduleDateDao;
        this.scheduleHolidayDao = scheduleHolidayDao;
    }

    /**
     * @param providerNos the providers
     * @param start       first date, inclusive
     * @param end         last date, exclusive
     * @return each provider's scheduled days, keyed by provider and date
     */
    public Map<Column, ScheduleDate> scheduleDates(List<String> providerNos, LocalDate start, LocalDate end) {
        Map<Column, ScheduleDate> days = new HashMap<>();
        if (providerNos.isEmpty()) {
            return days;
        }
        List<ScheduleDate> rows = scheduleDateDao.search_scheduledate_teamp(ScheduleWallClock.date(start),
                ScheduleWallClock.date(end.minusDays(1)), 'A', providerNos);
        if (rows == null) {
            return days;
        }
        for (ScheduleDate row : rows) {
            LocalDate date = ScheduleWallClock.localDate(row.getDate());
            if (date == null || row.getProviderNo() == null) {
                continue;
            }
            days.merge(new Column(row.getProviderNo(), date), row,
                    (kept, other) -> PRECEDENCE.compare(other, kept) > 0 ? other : kept);
        }
        return days;
    }

    /**
     * Whether a scheduled day marks the provider as working. Only {@code available '0'} marks a
     * day off, as in {@code appointmentprovideradminday.jsp} (which hides a provider whose row is
     * missing or {@code '0'}) and {@code appointmentprovideradminmonth.jsp} (which skips a
     * {@code '0'} day): the schedule editor writes {@code '1'}, but rows from older installs and
     * imports carry {@code 'Y'}, and both pages treat those as working days.
     *
     * @param day a provider's scheduled day, or {@code null}
     * @return {@code true} when there is a row and its {@code available} is not {@code '0'}
     */
    public static boolean available(ScheduleDate day) {
        return day != null && day.getAvailable() != '0';
    }

    /**
     * The month view's working days: each available day of the listed providers, as
     * {@code appointmentprovideradminmonth.jsp} prints it (a day marked unavailable is left out).
     *
     * @param days   the scheduled days from {@link #scheduleDates}
     * @param titles the month cell name of each provider to list; days of other providers are
     *               left out
     * @param sites  the view's sites
     * @return one entry per provider and date, in date order and then the order of {@code titles}
     */
    public List<ShiftEventDto> shifts(Map<Column, ScheduleDate> days, Map<String, String> titles,
                                      ScheduleSiteScope sites) {
        List<String> order = new ArrayList<>(titles.keySet());
        List<ShiftEventDto> shifts = new ArrayList<>();
        days.entrySet().stream()
                .filter(entry -> titles.containsKey(entry.getKey().providerNo()) && available(entry.getValue()))
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(Column::date)
                        .thenComparing(column -> order.indexOf(column.providerNo()))))
                .forEach(entry -> {
                    ScheduleDate day = entry.getValue();
                    String site = sites.shiftSite(day.getReason());
                    shifts.add(new ShiftEventDto(entry.getKey().providerNo(), titles.get(entry.getKey().providerNo()),
                            entry.getKey().date().toString(), day.getHour() == null ? "" : day.getHour(), site,
                            site == null ? null : sites.shortNames().getOrDefault(site, ""),
                            site == null ? null : sites.colours().get(site)));
                });
        return shifts;
    }

    /**
     * @param start first date, inclusive
     * @param end   last date, exclusive
     * @return the clinic holidays in the range, by date
     */
    public List<HolidayDto> holidays(LocalDate start, LocalDate end) {
        List<HolidayDto> holidays = new ArrayList<>();
        List<ScheduleHoliday> rows = scheduleHolidayDao.findAfterDate(ScheduleWallClock.date(start.minusDays(1)));
        if (rows == null) {
            return holidays;
        }
        for (ScheduleHoliday holiday : rows) {
            LocalDate date = ScheduleWallClock.localDate(holiday.getId());
            if (date != null && !date.isBefore(start) && date.isBefore(end)) {
                holidays.add(new HolidayDto(date.toString(), holiday.getHolidayName() == null ? "" : holiday.getHolidayName()));
            }
        }
        holidays.sort(Comparator.comparing(HolidayDto::date));
        return holidays;
    }
}
