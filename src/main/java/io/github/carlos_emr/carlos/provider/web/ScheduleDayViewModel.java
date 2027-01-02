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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminday.jsp,
 * appointmentFormsLinks.jspf, and appointmentPregnancy.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

import io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService.SchedulePageConfig;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModel.DashboardLink;

/**
 * Immutable view model for {@code provider/appointmentprovideradminday.jsp} and its included fragments
 * {@code appointmentFormsLinks.jspf} and {@code appointmentPregnancy.jspf}.
 *
 * @since 2027-01-01
 */
public record ScheduleDayViewModel(
        String titleUser,
        boolean mobileOptimized,
        String cssVersion,
        boolean hideReason,
        String contextPath,
        String loggedInProviderNo,
        String currentDateIso,
        String visibleProviderNos,
        String viewAllParam,
        int navView,
        boolean weekView,
        int weekNumber,
        String formattedDate,
        String provNum,
        String activeWeekProviderName,
        String userDisplayName,
        String logoUrl,
        boolean scheduleNavActive,
        boolean viewAllIsOne,
        String prevNavUrl,
        String nextNavUrl,
        String calendarUrl,
        String todayUrl,
        String monthUrl,
        String findProviderAction,
        String quickSearchAction,
        String scheduleViewAllUrl,
        String logoutUrl,
        String preferencesUrl,
        String scratchUrl,
        String resourceBaseUrl,
        boolean canSearch,
        boolean canOpenInbox,
        String inboxHref,
        String inboxUrl,
        boolean hasUnclaimedLab,
        String unclaimedLabHref,
        String unclaimedLabUrl,
        int newLabCount,
        boolean canOpenTickler,
        String ticklerUrl,
        int newTicklerCount,
        boolean canOpenMessenger,
        String messengerUrl,
        int newMessageCount,
        int newDemographicMessageCount,
        boolean canOpenConsultations,
        String consultationUrl,
        int agedConsultCount,
        boolean canOpenDocuments,
        String documentReportUrl,
        boolean canOpenReports,
        String reportIndexUrl,
        boolean canManageReferrals,
        String referralsUrl,
        boolean showWorkflow,
        String workflowUrl,
        boolean canOpenPrograms,
        String programsUrl,
        long programPendingCount,
        boolean canOpenAdministration,
        String administrationUrl,
        boolean canOpenDashboards,
        boolean canOpenSharedDashboard,
        String sharedDashboardUrl,
        List<DashboardLink> dashboards,
        boolean showDayLink,
        boolean showMonthLink,
        boolean multisites,
        String selectedSiteBgColor,
        List<SiteOption> siteOptions,
        List<GroupOption> groupOptions,
        List<ProviderOption> providerOptions,
        List<ProviderOption> weekProviderOptions,
        List<ClinicMessageItem> clinicMessages,
        boolean patientAlertsUnavailable,
        boolean ticklersUnavailable,
        List<ScheduleColumn> columns,
        SchedulePageConfig schedulePageConfig,
        Settings settings) {

    /** Creates immutable copies of all list fields. */
    public ScheduleDayViewModel {
        dashboards = List.copyOf(dashboards);
        siteOptions = List.copyOf(siteOptions);
        groupOptions = List.copyOf(groupOptions);
        providerOptions = List.copyOf(providerOptions);
        weekProviderOptions = List.copyOf(weekProviderOptions);
        clinicMessages = List.copyOf(clinicMessages);
        columns = List.copyOf(columns);
    }

    /** Clinic site option for the multisite selector. */
    public record SiteOption(String name, String bgColor, boolean selected) {
    }

    /** Provider group option for the schedule-view selector. */
    public record GroupOption(String value, String label, boolean selected) {
    }

    /** Provider option for the schedule-view or week-view selector. */
    public record ProviderOption(String providerNo, String label, boolean selected) {
    }

    /** Active clinic message banner item with its sessionStorage dismissal key. */
    public record ClinicMessageItem(String dismissKey, String message) {
    }

    /** One provider-day (or weekday) column in the schedule table. */
    public record ScheduleColumn(
            int index,
            String widthPercent,
            boolean altColor,
            boolean userAvailable,
            String providerNo,
            String providerName,
            String headerText,
            String dayLinkUrl,
            boolean showDaySheetButton,
            boolean toggleReasonEnabled,
            int visitsBefore,
            int visitsAfter,
            String firstHourDrawn,
            String endOfHoursDrawn,
            List<TimeRow> rows) {

        /** Creates an immutable copy of time rows. */
        public ScheduleColumn {
            rows = List.copyOf(rows);
        }
    }

    /** One time-slot row inside a provider column. */
    public record TimeRow(
            boolean showTimelineBefore,
            boolean evenHour,
            String slotLabel,
            String slotRangeTitle,
            String slotAddUrl,
            String slotConfirm,
            String slotAllowDay,
            String slotAllowWeek,
            String timeCode,
            String timeCodeColor,
            String timeCodeDescription,
            String timeCodeTextColor,
            List<AppointmentCell> appointments) {

        /** Creates an immutable copy of appointment cells starting in this row. */
        public TimeRow {
            appointments = List.copyOf(appointments);
        }
    }

    /** One appointment cell spanning one or more rows. */
    public record AppointmentCell(
            boolean restricted,
            boolean cancelled,
            boolean showTooltip,
            String providerNo,
            String bgColor,
            int rowSpan,
            String appointmentId,
            boolean showSiteBadge,
            String siteName,
            String siteBgColor,
            String statusUpdateUrl,
            String statusTitle,
            boolean showShortLetters,
            String shortLetters,
            String shortLetterColor,
            String statusImageUrl,
            String statusImageAlt,
            boolean critical,
            boolean hasPatient,
            String ticklerUrl,
            String ticklerNote,
            boolean showAlert,
            String alertText,
            boolean showNotes,
            String notesText,
            boolean showVersionWarning,
            String versionWarningTitle,
            boolean showRosterDollar,
            boolean showRosterHash,
            String rosterTitle,
            boolean preventionWarningUnavailable,
            boolean showPreventionWarning,
            String preventionWarningText,
            String editUrl,
            String tooltipFull,
            String tooltipShort,
            String displayName,
            String reasonCodeName,
            boolean showExpandedLinks,
            boolean showEformButton,
            String eformButtonUrl,
            boolean showEncounterButton,
            String encounterUrl,
            boolean showBillingNew,
            String billingNewUrl,
            boolean showBillingUpdate,
            String billingUpdateUrl,
            boolean showBillingUnbill,
            String billingUnbillUrl,
            boolean showMasterButton,
            String masterUrl,
            boolean showRxButton,
            String rxUrl,
            boolean showProgramReferral,
            String programReferralUrl,
            String doctorColor,
            boolean showBirthdayCake,
            String monthDay,
            String birthDay,
            List<FormLink> formLinks,
            List<FormLink> eformLinks,
            List<QuickLinkItem> quickLinks,
            List<FormLink> pregnancyLinks) {

        /** Creates immutable copies of link lists. */
        public AppointmentCell {
            formLinks = List.copyOf(formLinks);
            eformLinks = List.copyOf(eformLinks);
            quickLinks = List.copyOf(quickLinks);
            pregnancyLinks = List.copyOf(pregnancyLinks);
        }
    }

    /** Link item for forms, eForms, and pregnancy AR1/AR2 links. */
    public record FormLink(String label, String title, String url) {
    }

    /** Quick-link item rendered by {@code appointmentFormsLinks.jspf}. */
    public record QuickLinkItem(String label, String title, String url, boolean blocked, boolean hinExposed) {
    }

    /** Client-side settings serialized for {@code js/provider/appointmentDay.js}. */
    public record Settings(
            String contextPath,
            String updatePreferenceUrl,
            String loggedInProviderNo,
            int startHour,
            int endHour,
            int everyMin,
            String defaultServiceType,
            boolean prescriptionQrCodes,
            List<String> eformIds,
            List<String> encounterFormNames,
            String myGroupNo,
            String selectedSite,
            int year,
            int month,
            int day,
            String strYear,
            String strMonth,
            String strDay,
            int curYear,
            int curMonth,
            int curDay,
            String viewString,
            String paramYear,
            String paramMonth,
            String paramDay,
            String viewAllToggleValue,
            String rxEntryPath,
            int refreshSeconds,
            String heartbeatUrl,
            String inboxUrl,
            String unclaimedLabUrl,
            QuickSearchMessages quickSearchMessages,
            Shortcuts shortcuts) {

        /** Creates immutable copies of list fields. */
        public Settings {
            eformIds = List.copyOf(eformIds);
            encounterFormNames = List.copyOf(encounterFormNames);
        }
    }

    /** Localized quick-search UI strings. */
    public record QuickSearchMessages(
            String noPatientsFound,
            String addNewPatient,
            String badgeMasterFile,
            String badgeEChart,
            String badgePrescriptions,
            String badgeApptTitle,
            String labelDob,
            String labelHin,
            String noMrpAlert,
            String noSlotsAlert,
            String slotErrorAlert) {
    }

    /** Keyboard shortcut key codes and target URLs matching the legacy day sheet. */
    public record Shortcuts(
            int adminKey,
            String adminUrl,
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
