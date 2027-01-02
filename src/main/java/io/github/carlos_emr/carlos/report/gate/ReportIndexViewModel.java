/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Immutable view model for {@code report/reportindex.jsp}.
 *
 * @param showScheduleNav        boolean whether the schedule top navigation bar is rendered
 * @param scheduleNavQuerySuffix String optional {@code ?scheduleNav=1} link suffix
 * @param flatpickrLang          String allowlisted Flatpickr locale code ({@code en}, {@code es}, {@code fr}, {@code pl}, {@code pt})
 * @param today                  String default date value ({@code yyyy-M-d})
 * @param groups                 List&lt;GroupOption&gt; selectable provider group options
 * @param providers              List&lt;ProviderOption&gt; selectable provider options
 * @param hours                  List&lt;HourOption&gt; 0–23 hour options for day sheet time range
 * @param showWaitingList        boolean whether the waiting list management link is visible
 * @param waitingListRowNumber   int display row number for the waiting list entry
 * @param showBillingReport      boolean whether the billing report link is visible
 * @param billingReportRowNumber int display row number for the billing report entry
 * @param billingRegion          String uppercase billing region code (e.g. {@code ON}, {@code BC})
 * @param billingProviderNo      String logged-in provider number passed to the billing report URL
 * @param showProgramReport      boolean whether the program activity report link is visible
 * @param programReportRowNumber int display row number for the program report entry
 * @since 2027-01-01
 */
public record ReportIndexViewModel(
        boolean showScheduleNav,
        String scheduleNavQuerySuffix,
        String flatpickrLang,
        String today,
        List<GroupOption> groups,
        List<ProviderOption> providers,
        List<HourOption> hours,
        boolean showWaitingList,
        int waitingListRowNumber,
        boolean showBillingReport,
        int billingReportRowNumber,
        String billingRegion,
        String billingProviderNo,
        boolean showProgramReport,
        int programReportRowNumber) {

    public ReportIndexViewModel {
        scheduleNavQuerySuffix = scheduleNavQuerySuffix == null ? "" : scheduleNavQuerySuffix;
        flatpickrLang = flatpickrLang == null ? "en" : flatpickrLang;
        today = today == null ? "" : today;
        groups = groups == null ? List.of() : List.copyOf(groups);
        providers = providers == null ? List.of() : List.copyOf(providers);
        hours = hours == null ? List.of() : List.copyOf(hours);
        billingRegion = billingRegion == null ? "" : billingRegion;
        billingProviderNo = billingProviderNo == null ? "" : billingProviderNo;
    }

    /**
     * One provider-group option for the day sheet selector.
     *
     * @param optionValue String option value ({@code _grp_<group>})
     * @param groupName   String group display name
     * @param selected    boolean whether selected by default
     */
    public record GroupOption(String optionValue, String groupName, boolean selected) {
    }

    /**
     * One provider option for the day sheet selector.
     *
     * @param providerNo  String provider number
     * @param displayName String formatted provider name
     * @param selected    boolean whether selected by default
     */
    public record ProviderOption(String providerNo, String displayName, boolean selected) {
    }

    /**
     * One hour option for the day sheet time range selectors.
     *
     * @param hourValue     String 0–23 hour value
     * @param label         String 12-hour display label
     * @param startSelected boolean whether preselected as the start hour
     * @param endSelected   boolean whether preselected as the end hour
     */
    public record HourOption(String hourValue, String label, boolean startSelected, boolean endSelected) {
    }
}
