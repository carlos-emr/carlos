/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduleflipview.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.appt.JdbcApptImpl;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Builds {@link ScheduleFlipViewViewModel} for the multi-week provider availability grid.
 *
 * <p>DEF-062: the unused {@code originalpage=waitingList} navigation branch was removed; the
 * day-sheet links always point to {@code /provider/providercontrol}.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleFlipViewViewModelAssembler {

    private static final String DEFAULT_ROW_COLOR = "#FFFFE0";
    private static final String WEEKEND_ROW_COLOR = "#EEEEFF";
    private static final int DAYS_SHOWN = 31;
    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int MINUTES_PER_HOUR = 60;

    private final ProviderDao providerDao;
    private final MyGroupDao myGroupDao;
    private final OscarAppointmentDao appointmentDao;
    private final ScheduleTemplateDao scheduleTemplateDao;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final SiteDao siteDao;

    /**
     * Creates the assembler with all schedule and provider repositories.
     *
     * @param providerDao             ProviderDao lookup for the shown provider
     * @param myGroupDao              MyGroupDao lookup for group colleagues
     * @param appointmentDao          OscarAppointmentDao lookup for occupied appointments
     * @param scheduleTemplateDao     ScheduleTemplateDao lookup for scheduled day templates
     * @param scheduleTemplateCodeDao ScheduleTemplateCodeDao lookup for template code settings
     * @param siteDao                 SiteDao lookup for multisite badges
     */
    public ScheduleFlipViewViewModelAssembler(ProviderDao providerDao,
                                              MyGroupDao myGroupDao,
                                              OscarAppointmentDao appointmentDao,
                                              ScheduleTemplateDao scheduleTemplateDao,
                                              ScheduleTemplateCodeDao scheduleTemplateCodeDao,
                                              SiteDao siteDao) {
        this.providerDao = providerDao;
        this.myGroupDao = myGroupDao;
        this.appointmentDao = appointmentDao;
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.siteDao = siteDao;
    }

    /**
     * Assembles the 31-day availability grid starting from {@code startDateParam}.
     *
     * @param providerNo     String validated provider number
     * @param demographicNo  String optional patient number (never null)
     * @param originalPage   String preserved {@code originalpage} value
     * @param startDateParam String raw {@code startDate} parameter, or {@code null} when omitted
     * @param preference     ProviderPreference display hours, step minutes, and group number
     * @param contextPath    String web application context path
     * @param locale         Locale formatting locale
     * @return ScheduleFlipViewViewModel populated grid model
     * @throws ParseException when an explicit {@code startDateParam} cannot be parsed as {@code yyyy-MM-dd}
     */
    public ScheduleFlipViewViewModel assemble(String providerNo,
                                              String demographicNo,
                                              String originalPage,
                                              String startDateParam,
                                              ProviderPreference preference,
                                              String contextPath,
                                              Locale locale) throws ParseException {
        int startHour = preference != null ? preference.getStartHour() : 8;
        int endHour = preference != null ? preference.getEndHour() : 18;
        int step = preference != null && preference.getEveryMin() > 0 ? preference.getEveryMin() : 15;
        String myGroupNo = preference != null ? preference.getMyGroupNo() : "";
        String safeDemoNo = demographicNo != null ? demographicNo : "";
        String safeOriginalPage = originalPage != null ? originalPage : "schedule";

        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        JdbcApptImpl jdbc = multisites ? new JdbcApptImpl() : null;
        List<Site> sites = multisites ? siteDao.getAllSites() : List.of();

        SimpleDateFormat inform = new SimpleDateFormat("yyyy-MM-dd", locale);
        SimpleDateFormat outform = new SimpleDateFormat("EEE, yyyy/MM/dd", locale);
        GregorianCalendar now = new GregorianCalendar();
        String effectiveStartDate = startDateParam != null ? startDateParam : "today";
        if (!"today".equals(effectiveStartDate)) {
            now.setTime(inform.parse(effectiveStartDate));
        }

        GregorianCalendar cal = (GregorianCalendar) now.clone();
        GregorianCalendar lastMonth = (GregorianCalendar) now.clone();
        GregorianCalendar nextMonth = (GregorianCalendar) now.clone();
        lastMonth.add(Calendar.MONTH, -1);
        nextMonth.add(Calendar.MONTH, 1);

        String dayPageUrl = contextPath + "/provider/providercontrol";
        String changeProviderBaseUrl = contextPath + "/schedule/FlipView";
        String addAppointmentBaseUrl = contextPath + "/appointment/addappointment";
        String prevMonthUrl = monthUrl(contextPath, safeOriginalPage, providerNo, lastMonth, safeDemoNo);
        String nextMonthUrl = monthUrl(contextPath, safeOriginalPage, providerNo, nextMonth, safeDemoNo);

        List<ScheduleFlipViewViewModel.ProviderOption> providers =
                buildProviderOptions(providerNo, myGroupNo, multisites);

        int colsCode = (endHour - startHour) * MINUTES_PER_HOUR / step;
        List<String> hourHeaders = buildHourHeaders(colsCode, startHour, step);

        cal.add(Calendar.DATE, DAYS_SHOWN);
        String rangeEndText = cal.get(Calendar.YEAR) + "-" + (cal.get(Calendar.MONTH) + 1) + "-"
                + cal.get(Calendar.DATE);
        java.util.Date rangeEnd = ConversionUtils.fromDateString(rangeEndText);
        java.util.Date rangeStart = ConversionUtils.fromDateString(
                "today".equals(effectiveStartDate) ? inform.format(now.getTime()) : effectiveStartDate);

        // From the day before: a visit that runs past midnight also takes the next morning.
        Calendar dayBefore = (Calendar) now.clone();
        dayBefore.add(Calendar.DATE, -1);
        Map<String, Integer> appointmentCounts = countAppointments(
                appointmentDao.search_appt(dayBefore.getTime(), rangeEnd, providerNo), startHour, endHour, step);

        Map<String, String> dateTimeCodes = new HashMap<>();
        List<Object[]> schedules = scheduleTemplateDao.findSchedules(rangeStart, rangeEnd, providerNo);
        if (schedules != null) {
            for (Object[] result : schedules) {
                ScheduleTemplate template = (ScheduleTemplate) result[0];
                ScheduleDate scheduleDate = (ScheduleDate) result[1];
                dateTimeCodes.put(ConversionUtils.toDateString(scheduleDate.getDate()), template.getTimecode());
            }
        }

        Map<String, String> durations = new HashMap<>();
        Map<String, String> colors = new HashMap<>();
        Map<String, String> bookingLimits = new HashMap<>();
        Map<String, String> confirms = new HashMap<>();
        List<ScheduleTemplateCode> codes = new ArrayList<>(scheduleTemplateCodeDao.findAll());
        codes.sort(ScheduleTemplateCode.CodeComparator);
        for (ScheduleTemplateCode code : codes) {
            String key = String.valueOf(code.getCode());
            durations.put(key, code.getDuration());
            String color = code.getColor();
            colors.put(key, color == null || color.isEmpty() ? DEFAULT_ROW_COLOR : color);
            bookingLimits.put(key, String.valueOf(code.getBookinglimit()));
            confirms.put(key, code.getConfirm());
        }
        colors.put("-", "silver");
        colors.put("|", "gold");
        colors.put("||", "red");

        cal.add(Calendar.DATE, -DAYS_SHOWN);
        List<ScheduleFlipViewViewModel.DayRow> days = new ArrayList<>();
        for (int i = 0; i < DAYS_SHOWN; i++) {
            int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
            String rowColor = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY
                    ? WEEKEND_ROW_COLOR : DEFAULT_ROW_COLOR;
            int year = cal.get(Calendar.YEAR);
            int month = cal.get(Calendar.MONTH) + 1;
            int dayOfMonth = cal.get(Calendar.DATE);
            String tempDate = inform.format(inform.parse(year + "-" + month + "-" + dayOfMonth));

            String siteColor = "";
            String siteShortName = "";
            if (multisites && jdbc != null) {
                String loc = jdbc.getLocationFromSchedule(tempDate, providerNo);
                siteColor = SiteChoice.cssColor(ApptUtil.getColorFromLocation(sites, loc), "white");
                siteShortName = ApptUtil.getShortNameFromLocation(sites, loc);
            }

            String dayUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                    .with("year", year)
                    .with("month", month)
                    .with("day", dayOfMonth)
                    .with("view", 0)
                    .with("displaymode", "day")
                    .with("dboperation", "searchappointmentday");
            String dateLabel = outform.format(inform.parse(tempDate));

            List<ScheduleFlipViewViewModel.Slot> slots = buildSlots(
                    cal, tempDate, year, month, dayOfMonth, colsCode, startHour, step,
                    dateTimeCodes, appointmentCounts, durations, colors, bookingLimits, confirms);
            days.add(new ScheduleFlipViewViewModel.DayRow(
                    rowColor, siteColor, siteShortName, dayUrl, dateLabel, slots));
            cal.add(Calendar.DATE, 1);
        }

        return new ScheduleFlipViewViewModel(
                providerNo,
                safeDemoNo,
                safeOriginalPage,
                startDateParam != null ? startDateParam : "",
                multisites,
                prevMonthUrl,
                nextMonthUrl,
                changeProviderBaseUrl,
                addAppointmentBaseUrl,
                dayPageUrl,
                providers,
                hourHeaders,
                days);
    }

    private static String monthUrl(String contextPath, String originalPage, String providerNo,
                                   Calendar target, String demographicNo) {
        String date = target.get(Calendar.YEAR) + "-" + (target.get(Calendar.MONTH) + 1) + "-"
                + target.get(Calendar.DATE);
        return contextPath + LocalAddress.of("/schedule/FlipView")
                .with("originalpage", originalPage)
                .with("provider_no", providerNo)
                .with("startDate", date)
                .withOptional("demographic_no", demographicNo);
    }

    private List<ScheduleFlipViewViewModel.ProviderOption> buildProviderOptions(
            String providerNo, String myGroupNo, boolean multisites) {
        // The times below are this provider's: the list names them first, also when they are not in
        // the user's group. Without a selected entry a browser would show another provider's name.
        List<ScheduleFlipViewViewModel.ProviderOption> options = new ArrayList<>();
        Provider shownProvider = providerDao.getProvider(providerNo);
        String shownName = shownProvider == null ? providerNo
                : Misc.getShortStr(shownProvider.getLastName() + "," + shownProvider.getFirstName(), "", 12);
        options.add(new ScheduleFlipViewViewModel.ProviderOption(providerNo, shownName, true));

        if (!multisites) {
            List<MyGroup> members = myGroupDao.getGroupByGroupNo(myGroupNo);
            if (members != null) {
                for (MyGroup member : members) {
                    if (member.getId().getProviderNo().equals(providerNo)) {
                        continue;
                    }
                    String label = Misc.getShortStr(member.getLastName() + "," + member.getFirstName(), "", 12);
                    options.add(new ScheduleFlipViewViewModel.ProviderOption(
                            member.getId().getProviderNo(), label, false));
                }
            }
        }
        return options;
    }

    private static List<String> buildHourHeaders(int colsCode, int startHour, int step) {
        List<String> headers = new ArrayList<>(colsCode);
        for (int j = 0; j < colsCode; j++) {
            if (step < MINUTES_PER_HOUR) {
                int perHour = MINUTES_PER_HOUR / step;
                headers.add(j % perHour == 0 ? String.valueOf(j / perHour + startHour) : "");
            } else {
                headers.add(String.valueOf(j + startHour));
            }
        }
        return headers;
    }

    private static Map<String, Integer> countAppointments(List<Appointment> appointments,
                                                          int startHour, int endHour, int step) {
        Map<String, Integer> counts = new HashMap<>();
        if (appointments == null) {
            return counts;
        }
        for (Appointment appointment : appointments) {
            // A cancelled visit (C, CS, CV) or a deleted one (D) holds no time. One with no status does.
            String status = appointment.getStatus() == null ? "" : appointment.getStatus().trim();
            if (status.startsWith("C") || "D".equals(status)) {
                continue;
            }
            LocalDate visitDate = ScheduleWallClock.localDate(appointment.getAppointmentDate());
            for (LocalDate day : List.of(visitDate, visitDate.plusDays(1))) {
                ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(day, visitDate,
                        ScheduleWallClock.localTime(appointment.getStartTime()),
                        ScheduleWallClock.localTime(appointment.getEndTime())).orElse(null);
                if (taken == null) {
                    continue;
                }
                int startMinute = taken.firstMinute();
                int endMinute = taken.lastMinute();
                for (int k = startHour * MINUTES_PER_HOUR; k < (endHour + 1) * MINUTES_PER_HOUR; k += step) {
                    if (startMinute > k) {
                        continue;
                    }
                    // lastMinute() is inclusive, including the part of an overnight visit on this day.
                    if (endMinute >= k) {
                        int hour = k / MINUTES_PER_HOUR;
                        int min = k % MINUTES_PER_HOUR;
                        String key = day + (hour < 10 ? "0" : "") + hour + (min < 10 ? ":0" : ":") + min + ":00";
                        counts.merge(key, 1, Integer::sum);
                    } else {
                        break;
                    }
                }
            }
        }
        return counts;
    }

    private static List<ScheduleFlipViewViewModel.Slot> buildSlots(Calendar cal,
                                                                   String tempDate,
                                                                   int year,
                                                                   int month,
                                                                   int dayOfMonth,
                                                                   int colsCode,
                                                                   int startHour,
                                                                   int step,
                                                                   Map<String, String> dateTimeCodes,
                                                                   Map<String, Integer> appointmentCounts,
                                                                   Map<String, String> durations,
                                                                   Map<String, String> colors,
                                                                   Map<String, String> bookingLimits,
                                                                   Map<String, String> confirms) {
        // This calendar sets the end_time of an appointment one minute before the next slot.
        Calendar appointmentTime = Calendar.getInstance();
        appointmentTime.set(Calendar.HOUR_OF_DAY, startHour);
        appointmentTime.set(Calendar.MINUTE, 0);
        appointmentTime.add(Calendar.MINUTE, -1);

        String dayTimecode = dateTimeCodes.get(MyDateFormat.getMysqlStandardDate(year, month, dayOfMonth));
        List<ScheduleFlipViewViewModel.Slot> slots = new ArrayList<>(colsCode);
        for (int j = 0; j < colsCode; j++) {
            int hour = (startHour * MINUTES_PER_HOUR + j * step) / MINUTES_PER_HOUR;
            int min = j * step % MINUTES_PER_HOUR;
            appointmentTime.add(Calendar.MINUTE, step);

            String scheduleCode = "";
            String codeLabel;
            boolean emptyCode;
            String bookingLimit = "";
            if (dayTimecode != null && !dayTimecode.isEmpty()) {
                int slotMinutes = MINUTES_PER_DAY / dayTimecode.length();
                int ratio = (hour * MINUTES_PER_HOUR + min) / slotMinutes;
                if (ratio >= 0 && ratio < dayTimecode.length()) {
                    scheduleCode = dayTimecode.substring(ratio, ratio + 1);
                    codeLabel = scheduleCode;
                    emptyCode = false;
                    String rawLimit = bookingLimits.get(scheduleCode);
                    bookingLimit = rawLimit == null || "null".equals(rawLimit) ? "" : rawLimit;
                } else {
                    codeLabel = "";
                    emptyCode = true;
                }
            } else {
                codeLabel = "";
                emptyCode = true;
            }

            String bookingsText = "";
            int limit = bookingLimit.length() > 0 ? Integer.parseInt(bookingLimit) : 1;
            String key = tempDate + (hour < 10 ? "0" : "") + hour + (min < 10 ? ":0" : ":") + min + ":00";
            Integer count = appointmentCounts.get(key);
            if (count != null) {
                bookingsText = String.valueOf(count);
                int limitDelta = limit - count;
                if (limitDelta == 0) {
                    codeLabel = "-";
                    emptyCode = false;
                } else if (limitDelta == -1) {
                    codeLabel = "|";
                    emptyCode = false;
                } else if (limitDelta <= -2) {
                    codeLabel = "||";
                    emptyCode = false;
                }
            }

            Calendar minDate = Calendar.getInstance();
            minDate.set(Calendar.HOUR_OF_DAY, cal.get(Calendar.HOUR_OF_DAY));
            minDate.set(Calendar.MINUTE, cal.get(Calendar.MINUTE));
            minDate.set(Calendar.SECOND, cal.get(Calendar.SECOND));
            minDate.set(Calendar.MILLISECOND, cal.get(Calendar.MILLISECOND));
            String allowDay = cal.equals(minDate) ? "Yes" : "No";
            minDate.add(Calendar.DATE, 7);
            String allowWeek = cal.before(minDate) ? "Yes" : "No";

            String bgColor = emptyCode ? "" : colors.getOrDefault(codeLabel, "");
            String title = hour + ":" + (min < 10 ? "0" : "") + min;
            String startTime = (hour < 10 ? "0" : "") + hour + ":" + (min < 10 ? "0" : "") + min;
            String endTime = appointmentTime.get(Calendar.HOUR_OF_DAY) + ":" + appointmentTime.get(Calendar.MINUTE);
            String duration = durations.getOrDefault(scheduleCode, "");
            String confirm = confirms.getOrDefault(scheduleCode, "");
            slots.add(new ScheduleFlipViewViewModel.Slot(
                    bgColor, title, year, month, dayOfMonth, startTime, endTime,
                    duration != null ? duration : "", confirm != null ? confirm : "",
                    allowDay, allowWeek, codeLabel, emptyCode, bookingsText, bookingLimit));
        }
        return slots;
    }
}
