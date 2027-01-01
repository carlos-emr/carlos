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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplateapplying.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.List;

/**
 * View model for the provider weekly schedule template assignment page ({@code scheduletemplateapplying.jsp}).
 *
 * @param htmlLang          BCP-47 language tag for the {@code <html>} element
 * @param providerNo        target provider number
 * @param providerName      target provider display name
 * @param templateSelection session-bound token identifying the originally opened period
 * @param alternate         {@code true} when alternate-week mode is active
 * @param showWeekB         {@code true} when week B rows should be rendered
 * @param moreAddr          {@code true} when site/location selectors are shown
 * @param multisites        {@code true} when multisite coloring and site-access rules apply
 * @param syear             start year input value
 * @param smonth            start month input value
 * @param sday              start day input value
 * @param eyear             end year input value
 * @param emonth            end month input value
 * @param eday              end day input value
 * @param periods           existing recurring periods for the provider
 * @param weekA             seven rows for week A (Sunday through Saturday)
 * @param weekB             seven rows for week B when {@code showWeekB} is true, empty otherwise
 * @param templates         Public and provider-specific day templates
 * @param templateListSize  listbox height ({@code 22} in alternate mode, {@code 11} otherwise)
 * @param availableValue    hidden {@code available} field value ({@code A} or {@code 1})
 * @param settings          JSON-serialized configuration and messages read by the page script
 * @since 2026-12-31
 */
public record ScheduleTemplateApplyingViewModel(
        String htmlLang,
        String providerNo,
        String providerName,
        String templateSelection,
        boolean alternate,
        boolean showWeekB,
        boolean moreAddr,
        boolean multisites,
        String syear,
        String smonth,
        String sday,
        String eyear,
        String emonth,
        String eday,
        List<PeriodOption> periods,
        List<DayRow> weekA,
        List<DayRow> weekB,
        List<TemplateOption> templates,
        int templateListSize,
        String availableValue,
        Settings settings) {

    /** Creates a view model with immutable copies of all lists. */
    public ScheduleTemplateApplyingViewModel {
        periods = List.copyOf(periods);
        weekA = List.copyOf(weekA);
        weekB = List.copyOf(weekB);
        templates = List.copyOf(templates);
    }

    /**
     * Returns a copy carrying the published {@code templateSelection} token.
     *
     * @param selection session-bound selection token
     * @return updated view model
     */
    public ScheduleTemplateApplyingViewModel withTemplateSelection(String selection) {
        return new ScheduleTemplateApplyingViewModel(
                htmlLang, providerNo, providerName, selection, alternate, showWeekB, moreAddr, multisites,
                syear, smonth, sday, eyear, emonth, eday, periods, weekA, weekB, templates,
                templateListSize, availableValue, settings);
    }

    /**
     * One existing recurring schedule period in the dropdown.
     *
     * @param sdate    start date ({@code yyyy-MM-dd})
     * @param label    display label ({@code sdate ~ edate})
     * @param selected {@code true} when this period is currently selected
     */
    public record PeriodOption(String sdate, String label, boolean selected) {
    }

    /**
     * One weekday row in week A or week B.
     *
     * @param rowClass             table row CSS class (may be empty)
     * @param checkboxName         checkbox input name (e.g., {@code checksun}, {@code checksun2})
     * @param dayValue             numeric day value ({@code 1}..{@code 7})
     * @param labelKey             resource bundle key for the weekday label
     * @param checked              {@code true} when the weekday is checked
     * @param excludedSiteSelected {@code true} when a site manager cannot edit this row's assigned site
     * @param fromName             template text field name (e.g., {@code sunfrom1}, {@code sunfrom2})
     * @param templateValue        current template name value
     * @param buttonName           transfer button name (e.g., {@code sunto1}, {@code sunto2})
     * @param weekB                {@code true} for week B rows
     * @param addrName             location select name (e.g., {@code sunaddr1}, {@code sunaddr2})
     * @param selectedSiteColor    validated CSS color of the selected site in multisite mode
     * @param siteOptions          selectable locations for this row
     */
    public record DayRow(
            String rowClass,
            String checkboxName,
            String dayValue,
            String labelKey,
            boolean checked,
            boolean excludedSiteSelected,
            String fromName,
            String templateValue,
            String buttonName,
            boolean weekB,
            String addrName,
            String selectedSiteColor,
            List<SiteOption> siteOptions) {

        /** Creates a day row with an immutable copy of its site options. */
        public DayRow {
            siteOptions = List.copyOf(siteOptions);
        }
    }

    /**
     * One site/location option in a weekday row's selector.
     *
     * @param value    location name
     * @param color    validated CSS background color in multisite mode, empty otherwise
     * @param selected {@code true} when selected
     */
    public record SiteOption(String value, String color, boolean selected) {
    }

    /**
     * One template entry in the right-hand listbox.
     *
     * @param name  template name
     * @param label display label ({@code name |summary})
     */
    public record TemplateOption(String name, String label) {
    }

    /**
     * Configuration and localized messages passed to {@code scheduletemplateapplying.js}.
     *
     * @param providerNo          target provider number
     * @param providerName        target provider display name
     * @param templateApplyingUrl base URL for selecting a period
     * @param deleteUrl           POST target URL for deleting a period
     * @param displayTemplateUrl  GET target URL for template previews
     * @param alternate           {@code true} when alternate-week serialization is active
     * @param moreAddr            {@code true} when location selectors are present
     * @param messages            localized client-side messages
     */
    public record Settings(
            String providerNo,
            String providerName,
            String templateApplyingUrl,
            String deleteUrl,
            String displayTemplateUrl,
            boolean alternate,
            boolean moreAddr,
            Messages messages) {
    }

    /**
     * Localized strings used in alerts, confirmations, and preview fallbacks.
     *
     * @param msgDeleteConfirmation delete confirmation prompt
     * @param msgIncorrectOutput    invalid date alert on change
     * @param msgInputDate          missing date alert on submit
     * @param msgInputCorrectDate   invalid date alert on submit
     * @param msgDateOrder          start-after-end alert on submit
     * @param msgSelectDay          no weekday checked alert on submit
     * @param previewUnavailable    fallback text when template preview fetch fails
     */
    public record Messages(
            String msgDeleteConfirmation,
            String msgIncorrectOutput,
            String msgInputDate,
            String msgInputCorrectDate,
            String msgDateOrder,
            String msgSelectDay,
            String previewUnavailable) {
    }
}
