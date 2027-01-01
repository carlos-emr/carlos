/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.List;
import java.util.Map;

/**
 * What {@code WEB-INF/jsp/schedule/workspace.jsp} renders: the page frame around the calendar. The
 * appointments themselves are never in it; {@code workspace-calendar.js} loads them from
 * {@code /schedule/workspace/events}.
 *
 * <p>Everything here has already been checked against the caller's rights: the group and site
 * choices are only those the caller is offered, and the view links are only those the caller may
 * open.</p>
 *
 * @param assetVersion        cache-busting token appended to first-party script and stylesheet URLs
 * @param fullCalendarLocale  the FullCalendar locale file to load ({@code fr}, {@code es},
 *                            {@code pl} or {@code pt-br}); empty for English, which is built in
 * @param configJson          the page's settings for the scripts, as JSON (the JSP HTML-attribute
 *                            encodes it into a data attribute)
 * @param legacyUrl           the legacy schedule for the same date, view, provider and site
 * @param mode                the view the page opens in ({@code day}, {@code week}, {@code month}
 *                            or {@code timeline})
 * @param viewAll             whether unscheduled providers are shown ({@code viewall=1})
 * @param canDay              whether the caller may open the day, week and timeline views
 *                            ({@code _day r})
 * @param canMonth            whether the caller may open the month view ({@code _month r})
 * @param weekProviderName    the week view's provider, for the toolbar; empty outside the week view
 * @param groupOptions        the group selector's choices after the default
 * @param selectedGroup       the selected choice's value ({@code _grp_<group>}, a provider number,
 *                            or {@code .default})
 * @param groupSessionOnly    whether the selected group applies to this session only (the caller
 *                            cannot save preferences)
 * @param multisites          whether the clinic schedules by site
 * @param sites               the sites the caller may choose
 * @param selectedSite        the selected site, empty for all clinics
 * @param selectedSiteColour  the selected site's colour, empty when none
 * @param clinicMessages      the active clinic messages, in the legacy order
 * @param clinicMessagesFailed whether the clinic messages could not be loaded (the page says so)
 * @param labels              the page's words by message key, in the request locale, as plain text:
 *                            markup removed and character references decoded (the JSP encodes them)
 * @param expiredDays         password expiry warning days from the session, or empty when none
 * @since 2026-12-21
 */
public record ScheduleWorkspaceViewModel(String assetVersion, String fullCalendarLocale, String configJson,
                                         String legacyUrl, String mode, boolean viewAll, boolean canDay,
                                         boolean canMonth, String weekProviderName,
                                         List<ScheduleResourceResolver.GroupOption> groupOptions,
                                         String selectedGroup, boolean groupSessionOnly, boolean multisites,
                                         List<SiteOption> sites, String selectedSite, String selectedSiteColour,
                                         List<ScheduleRangeDto.ClinicMessageDto> clinicMessages, boolean clinicMessagesFailed,
                                         Map<String, String> labels, String expiredDays) {

    /**
     * Convenience constructor when no password expiry warning is present.
     */
    public ScheduleWorkspaceViewModel(String assetVersion, String fullCalendarLocale, String configJson,
                                      String legacyUrl, String mode, boolean viewAll, boolean canDay,
                                      boolean canMonth, String weekProviderName,
                                      List<ScheduleResourceResolver.GroupOption> groupOptions,
                                      String selectedGroup, boolean groupSessionOnly, boolean multisites,
                                      List<SiteOption> sites, String selectedSite, String selectedSiteColour,
                                      List<ScheduleRangeDto.ClinicMessageDto> clinicMessages, boolean clinicMessagesFailed,
                                      Map<String, String> labels) {
        this(assetVersion, fullCalendarLocale, configJson, legacyUrl, mode, viewAll, canDay, canMonth,
                weekProviderName, groupOptions, selectedGroup, groupSessionOnly, multisites, sites, selectedSite,
                selectedSiteColour, clinicMessages, clinicMessagesFailed, labels, "");
    }

    /**
     * Returns this model with {@code expiredDays} updated, or {@code this} when unchanged.
     *
     * @param value String password expiry days warning (null treated as empty)
     * @return ScheduleWorkspaceViewModel view model carrying the requested value
     */
    public ScheduleWorkspaceViewModel withExpiredDays(String value) {
        String normalized = value == null ? "" : value;
        if (normalized.equals(expiredDays)) {
            return this;
        }
        return new ScheduleWorkspaceViewModel(assetVersion, fullCalendarLocale, configJson, legacyUrl, mode, viewAll,
                canDay, canMonth, weekProviderName, groupOptions, selectedGroup, groupSessionOnly, multisites, sites,
                selectedSite, selectedSiteColour, clinicMessages, clinicMessagesFailed, labels, normalized);
    }

    /**
     * One site the caller may choose.
     *
     * @param name   the site name (the value the selector posts)
     * @param colour its CSS colour, empty when it has none
     */
    public record SiteOption(String name, String colour) {
    }
}
