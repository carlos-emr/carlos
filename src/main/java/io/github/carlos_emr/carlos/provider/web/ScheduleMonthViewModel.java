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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * Immutable view model for {@code provider/appointmentprovideradminmonth.jsp}.
 *
 * @param strYear                displayed four-digit year
 * @param strMonth               displayed two-digit month
 * @param strDay                 displayed two-digit day
 * @param monthTitle             localized name of the displayed month
 * @param prevMonthTitle         localized name of the previous month
 * @param nextMonthTitle         localized name of the next month
 * @param prevMonthUrl           navigation URL for the previous month
 * @param nextMonthUrl           navigation URL for the next month
 * @param viewAllUrl             navigation URL for today's day sheet showing all providers
 * @param todayUrl               navigation URL for today's day sheet
 * @param jumpAction             POST target for the jump-to-date form
 * @param view                   zoom view flag ({@code 0} or {@code 1})
 * @param curProvider            raw {@code curProvider} value preserved for jump-to-date form
 * @param curProviderName        raw {@code curProviderName} value preserved for jump-to-date form
 * @param multisites             whether multisite selection is enabled
 * @param selectedSiteBgColor    sanitized CSS background color for the site selector
 * @param siteOptions            offered active clinic sites
 * @param allProvidersSelected   whether {@code all} is selected in the provider selector
 * @param groupOptions           selectable schedule groups
 * @param providerOptions        selectable active providers
 * @param weeks                  rows of the main monthly schedule calendar
 * @param lastMonth              mini-calendar for the preceding month
 * @param nextMonth              mini-calendar for the following month
 * @param settings               client-side configuration for {@code js/provider/appointmentMonth.js}
 * @since 2027-01-01
 */
public record ScheduleMonthViewModel(
        String strYear,
        String strMonth,
        String strDay,
        String monthTitle,
        String prevMonthTitle,
        String nextMonthTitle,
        String prevMonthUrl,
        String nextMonthUrl,
        String viewAllUrl,
        String todayUrl,
        String jumpAction,
        int view,
        String curProvider,
        String curProviderName,
        boolean multisites,
        String selectedSiteBgColor,
        List<SiteOption> siteOptions,
        boolean allProvidersSelected,
        List<GroupOption> groupOptions,
        List<ProviderOption> providerOptions,
        List<CalendarWeek> weeks,
        MiniMonth lastMonth,
        MiniMonth nextMonth,
        Settings settings) {

    /** Creates immutable copies of all list fields. */
    public ScheduleMonthViewModel {
        siteOptions = List.copyOf(siteOptions);
        groupOptions = List.copyOf(groupOptions);
        providerOptions = List.copyOf(providerOptions);
        weeks = List.copyOf(weeks);
    }

    /** Clinic site option for the multisite dropdown. */
    public record SiteOption(String name, String bgColor, boolean selected) {
    }

    /** Provider group option for the schedule-view dropdown. */
    public record GroupOption(String value, String label, boolean selected) {
    }

    /** Provider option for the schedule-view dropdown. */
    public record ProviderOption(String providerNo, String label, boolean selected) {
    }

    /** One row of the main month schedule grid. */
    public record CalendarWeek(List<CalendarDay> days) {
        /** Creates an immutable copy of day cells. */
        public CalendarWeek {
            days = List.copyOf(days);
        }
    }

    /** One day cell in the main month schedule grid. */
    public record CalendarDay(
            boolean blank,
            int dayOfMonth,
            boolean holiday,
            String holidayName,
            String dayUrl,
            List<ScheduleEntry> entries) {

        /** Creates an immutable copy of schedule entries. */
        public CalendarDay {
            entries = List.copyOf(entries);
        }
    }

    /** One scheduled provider line inside a day cell. */
    public record ScheduleEntry(
            String providerShortName,
            String hour,
            boolean showSiteBadge,
            String siteBgColor,
            String siteShortName) {
    }

    /** Mini-calendar model for previous and next month navigation tables. */
    public record MiniMonth(
            String heading,
            String navUrl,
            String navTitle,
            List<MiniWeek> weeks) {

        /** Creates an immutable copy of week rows. */
        public MiniMonth {
            weeks = List.copyOf(weeks);
        }
    }

    /** One row of a mini-calendar table, including optional week-view link. */
    public record MiniWeek(int weekIndex, String weekHref, List<MiniDay> days) {
        /** Creates an immutable copy of day cells. */
        public MiniWeek {
            days = List.copyOf(days);
        }
    }

    /** One day cell inside a mini-calendar row. */
    public record MiniDay(boolean blank, int dayOfMonth, boolean selectedDay, String dayUrl) {
    }

    /**
     * Settings serialized to {@code data-settings} for {@code js/provider/appointmentMonth.js}.
     *
     * @param updatePreferenceUrl base POST URL with no query string (DEF-008)
     * @param curUserNo           signed-in provider number
     * @param startHour           preferred schedule start hour
     * @param endHour             preferred schedule end hour
     * @param everyMin            preferred slot length in minutes
     * @param eformIds            configured appointment-screen eForm IDs
     * @param encounterFormNames  configured appointment-screen encounter form names
     * @param tabAlertsUrl        URL for {@code /provider/ViewTabAlertsRefresh}
     * @param siteBaseUrl         month reload URL prefix without {@code site} or provider parameters
     * @param myGroupNo           current group number (or {@code "all"})
     * @param providerView        current {@code providerview} value
     * @param viewAllToggleValue  value passed to {@code review()} on Alt+V shortcut
     * @param shortcuts           keyboard shortcut destinations and key codes
     */
    public record Settings(
            String updatePreferenceUrl,
            String curUserNo,
            int startHour,
            int endHour,
            int everyMin,
            List<String> eformIds,
            List<String> encounterFormNames,
            String tabAlertsUrl,
            String siteBaseUrl,
            String myGroupNo,
            String providerView,
            String viewAllToggleValue,
            Shortcuts shortcuts) {

        /** Creates immutable copies of form ID and name lists. */
        public Settings {
            eformIds = List.copyOf(eformIds);
            encounterFormNames = List.copyOf(encounterFormNames);
        }
    }

    /**
     * Keyboard shortcut key codes and target URLs matching legacy month-view shortcuts.
     */
    public record Shortcuts(
            int adminKey,
            String adminUrl,
            int billingKey,
            String billingUrl,
            int calendarKey,
            String calendarUrl,
            int edocKey,
            String edocUrl,
            int resourcesKey,
            String resourcesUrl,
            int helpKey,
            String helpUrl,
            int ticklerKey,
            String ticklerUrl,
            String ticklerTitle,
            int labKey,
            String labUrl,
            String labTitle,
            int msgKey,
            String msgUrl,
            int monthKey,
            String monthUrl,
            int conKey,
            String conUrl,
            int reportKey,
            String reportUrl,
            int prefKey,
            String prefUrl,
            int searchKey,
            String searchUrl,
            int dayKey,
            String dayUrl,
            int viewKey,
            int workflowKey,
            String workflowUrl,
            String workflowTitle,
            int logoutKey,
            String logoutUrl) {
    }
}
