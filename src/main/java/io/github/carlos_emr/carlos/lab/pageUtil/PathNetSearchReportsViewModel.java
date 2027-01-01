/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CA/BC/searchreports.jsp}.
 *
 * @param providerNo String selected provider filter
 * @param start String start date filter text
 * @param end String end date filter text
 * @param providers List of selectable provider filter options
 * @param reportBaseUrl String base URL for opening individual reports
 * @param sortLabIdUrl String sort link for lab ID
 * @param sortPatientNameUrl String sort link for patient name
 * @param sortOrderingProviderUrl String sort link for ordering provider
 * @param sortCopiesToUrl String sort link for copies-to
 * @param sortStatusUrl String sort link for status
 * @param sortSignedOnUrl String sort link for signed date
 * @param sortSigningProviderUrl String sort link for signing provider
 * @param sortDateReceivedUrl String sort link for date received
 * @param rows List of matching report rows
 * @since 2027-01-01
 */
public record PathNetSearchReportsViewModel(
        String providerNo,
        String start,
        String end,
        List<ProviderOption> providers,
        String reportBaseUrl,
        String sortLabIdUrl,
        String sortPatientNameUrl,
        String sortOrderingProviderUrl,
        String sortCopiesToUrl,
        String sortStatusUrl,
        String sortSignedOnUrl,
        String sortSigningProviderUrl,
        String sortDateReceivedUrl,
        List<Row> rows) {

    /** Creates an immutable view model. */
    public PathNetSearchReportsViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** Provider filter dropdown entry. */
    public record ProviderOption(String value, String label, boolean selected) {
    }

    /** One search result row. */
    public record Row(
            String pid,
            String patientName,
            List<String> orderingProviders,
            List<String> copiesTo,
            String statusLabel,
            String signedDate,
            String signingProvider,
            String dateReceived,
            boolean odd) {

        /** Creates an immutable row record. */
        public Row {
            orderingProviders = orderingProviders == null ? List.of() : List.copyOf(orderingProviders);
            copiesTo = copiesTo == null ? List.of() : List.copyOf(copiesTo);
        }
    }
}
