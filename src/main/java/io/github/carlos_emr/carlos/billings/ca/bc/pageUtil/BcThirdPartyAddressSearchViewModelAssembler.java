/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: extracted from billing/CA/BC/onSearch3rdBillAddr.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.commons.text.WordUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcThirdPartyAddressSearchViewModel.AddressRow;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;

/**
 * Assembles {@link BcThirdPartyAddressSearchViewModel} for BC {@code onSearch3rdBillAddr.jsp},
 * preserving the legacy pagination bounds, submit triggers, and capitalization rules.
 *
 * @since 2027-01-01
 */
@Service
public class BcThirdPartyAddressSearchViewModelAssembler {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 200;
    private static final Set<String> SEARCH_SUBMIT_VALUES = Set.of("Search", "Next Page", "Last Page");

    private final Billing3rdPartyAddressDao addresses;

    /**
     * Creates the assembler backed by the third-party billing address DAO.
     *
     * @param addresses Billing3rdPartyAddressDao repository for third-party billing addresses
     */
    public BcThirdPartyAddressSearchViewModelAssembler(Billing3rdPartyAddressDao addresses) {
        this.addresses = Objects.requireNonNull(addresses);
    }

    /**
     * Builds the search view model for a BC third-party billing address popup request.
     *
     * @param param      String optional opener target field ({@code param})
     * @param param2     String optional secondary opener target field ({@code param2})
     * @param keyword    String optional search keyword
     * @param searchMode String optional search column mode (defaults to {@code search_name})
     * @param orderBy    String optional ordering column (defaults to {@code company_name})
     * @param limit1     String optional starting offset
     * @param limit2     String optional page size (clamped to 1..200, default 20)
     * @param submit     String optional submit trigger; queries only on {@code Search}, {@code Next Page}, or {@code Last Page}
     * @return BcThirdPartyAddressSearchViewModel populated with matching rows and pagination offsets
     */
    @Transactional(readOnly = true)
    public BcThirdPartyAddressSearchViewModel assemble(
            String param,
            String param2,
            String keyword,
            String searchMode,
            String orderBy,
            String limit1,
            String limit2,
            String submit) {
        int requestedSize = NumberUtils.toInt(limit2, DEFAULT_PAGE_SIZE);
        int pageSize = requestedSize < 1 ? DEFAULT_PAGE_SIZE : Math.min(requestedSize, MAX_PAGE_SIZE);
        int offset = Math.max(0, NumberUtils.toInt(limit1, 0));

        String safeParam = param == null ? "" : param;
        String safeParam2 = param2 == null ? "" : param2;
        String safeKeyword = keyword == null ? "" : keyword;
        String effectiveMode = StringUtils.isBlank(searchMode) ? "search_name" : searchMode;
        String effectiveOrderBy = StringUtils.isBlank(orderBy) ? "company_name" : orderBy;

        List<AddressRow> rows = List.of();
        if (submit != null && SEARCH_SUBMIT_VALUES.contains(submit)) {
            rows = addresses.findAddresses(
                            effectiveMode,
                            effectiveOrderBy,
                            safeKeyword,
                            Integer.toString(offset),
                            Integer.toString(pageSize))
                    .stream()
                    .map(BcThirdPartyAddressSearchViewModelAssembler::toRow)
                    .toList();
        }

        Integer previousOffset = offset > 0 ? Math.max(0, offset - pageSize) : null;
        Integer nextOffset = rows.size() == pageSize && offset <= Integer.MAX_VALUE - pageSize
                ? offset + pageSize
                : null;

        return new BcThirdPartyAddressSearchViewModel(
                safeParam,
                safeParam2,
                safeKeyword,
                effectiveMode,
                effectiveOrderBy,
                pageSize,
                offset,
                rows,
                previousOffset,
                nextOffset);
    }

    private static AddressRow toRow(Billing3rdPartyAddress address) {
        String attention = StringUtils.trimToEmpty(address.getAttention());
        String companyName = StringUtils.trimToEmpty(address.getCompanyName());
        String streetAddress = StringUtils.trimToEmpty(address.getAddress());
        String city = StringUtils.trimToEmpty(address.getCity());
        String province = StringUtils.trimToEmpty(address.getProvince());
        String postcode = StringUtils.trimToEmpty(address.getPostalCode());
        String telephone = StringUtils.trimToEmpty(address.getTelephone());
        String fax = StringUtils.trimToEmpty(address.getFax());

        return new AddressRow(
                attention,
                companyName,
                WordUtils.capitalize(companyName.toLowerCase(Locale.ROOT)),
                streetAddress,
                WordUtils.capitalize(streetAddress.toLowerCase(Locale.ROOT)),
                city,
                province,
                postcode,
                telephone,
                fax,
                formatBillTo(attention, companyName, streetAddress, city, province, telephone, fax));
    }

    private static String formatBillTo(
            String attention,
            String companyName,
            String streetAddress,
            String city,
            String province,
            String telephone,
            String fax) {
        StringBuilder billTo = new StringBuilder();
        if (!attention.isEmpty()) {
            billTo.append(attention).append('\n');
        }
        if (!companyName.isEmpty()) {
            billTo.append(companyName).append('\n');
        }
        if (!streetAddress.isEmpty()) {
            billTo.append(streetAddress).append('\n');
        }
        if (!city.isEmpty()) {
            billTo.append(city).append(' ');
        }
        if (!province.isEmpty()) {
            billTo.append(province).append('\n');
        }
        if (!telephone.isEmpty()) {
            billTo.append(telephone).append('\n');
        }
        if (!fax.isEmpty()) {
            billTo.append(fax).append('\n');
        }
        return billTo.toString();
    }
}
