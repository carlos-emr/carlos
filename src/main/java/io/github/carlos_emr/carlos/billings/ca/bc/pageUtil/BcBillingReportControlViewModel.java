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
 * Modifications by CARLOS Contributors, 2026: derived from billingReportCenter.jsp and billingReportControl.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view model for BC {@code billingReportCenter.jsp} and {@code billingReportControl.jsp}.
 *
 * @param reportAction       String selected report action ({@code unbilled}, {@code billed}, {@code unsettled}, {@code billob}, {@code flu}, or blank)
 * @param providerView       String selected provider number (defaults to {@code "all"})
 * @param xmlVdate           String start date filter
 * @param xmlAppointmentDate String end date filter
 * @param curYear            int current calendar year for date picker links
 * @param curMonth           int current 1-based calendar month for date picker links
 * @param curDay             int current day of month
 * @param includeNoShow      boolean whether No-Show appointments are opted into the unbilled report
 * @param includeCancelled   boolean whether Cancelled appointments are opted into the unbilled report
 * @param providerOptions    List of selectable report providers
 * @since 2027-01-01
 */
public record BcBillingReportControlViewModel(
        String reportAction,
        String providerView,
        String xmlVdate,
        String xmlAppointmentDate,
        int curYear,
        int curMonth,
        int curDay,
        boolean includeNoShow,
        boolean includeCancelled,
        List<ProviderOption> providerOptions) {

    public BcBillingReportControlViewModel {
        reportAction = reportAction == null ? "" : reportAction;
        providerView = providerView == null ? "all" : providerView;
        xmlVdate = xmlVdate == null ? "" : xmlVdate;
        xmlAppointmentDate = xmlAppointmentDate == null ? "" : xmlAppointmentDate;
        providerOptions = providerOptions == null ? List.of() : List.copyOf(providerOptions);
    }

    /**
     * Selectable provider entry for the billing report dropdown.
     *
     * @param providerNo String provider number
     * @param firstName  String provider first name
     * @param lastName   String provider last name
     */
    public record ProviderOption(String providerNo, String firstName, String lastName) {
    }
}
