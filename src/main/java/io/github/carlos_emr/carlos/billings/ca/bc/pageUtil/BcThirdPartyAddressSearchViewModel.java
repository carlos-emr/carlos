/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view model for BC {@code billing/CA/BC/onSearch3rdBillAddr.jsp}, the popup used to
 * search and pick a third-party bill-to address for a private bill receipt.
 *
 * @param targetParam    String optional opener target field ({@code param} request parameter)
 * @param targetParam2   String optional secondary opener target field ({@code param2} request parameter)
 * @param keyword        String search keyword, or empty string when not provided
 * @param searchMode     String selected search column mode (defaults to {@code search_name})
 * @param orderBy        String selected ordering column (defaults to {@code company_name})
 * @param pageSize       int clamped page size (1..200)
 * @param offset         int non-negative starting offset
 * @param addresses      List of matching {@link AddressRow} entries for the current page
 * @param previousOffset Integer offset for the previous page, or {@code null} on the first page
 * @param nextOffset     Integer offset for the next page, or {@code null} when no further page exists
 * @since 2027-01-01
 */
public record BcThirdPartyAddressSearchViewModel(
        String targetParam,
        String targetParam2,
        String keyword,
        String searchMode,
        String orderBy,
        int pageSize,
        int offset,
        List<AddressRow> addresses,
        Integer previousOffset,
        Integer nextOffset) {

    /**
     * Copies the address list so the view model remains immutable.
     */
    public BcThirdPartyAddressSearchViewModel {
        targetParam = targetParam == null ? "" : targetParam;
        targetParam2 = targetParam2 == null ? "" : targetParam2;
        keyword = keyword == null ? "" : keyword;
        searchMode = searchMode == null || searchMode.isBlank() ? "search_name" : searchMode;
        orderBy = orderBy == null || orderBy.isBlank() ? "company_name" : orderBy;
        addresses = addresses == null ? List.of() : List.copyOf(addresses);
    }

    /**
     * Single third-party address entry returned by the BC address book search.
     *
     * @param attention          String raw attention line
     * @param companyName        String raw company name for filling the opener form
     * @param displayCompanyName String title-cased company name for table display
     * @param address            String raw street address for filling the opener form
     * @param displayAddress     String title-cased street address for table display
     * @param city               String city name
     * @param province           String province code/name
     * @param postcode           String postal code
     * @param telephone          String phone number
     * @param fax                String fax number
     * @param billTo             String formatted multi-line address block when filling an allowlisted target field
     */
    public record AddressRow(
            String attention,
            String companyName,
            String displayCompanyName,
            String address,
            String displayAddress,
            String city,
            String province,
            String postcode,
            String telephone,
            String fax,
            String billTo) {
    }
}
