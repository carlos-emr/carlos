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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyBillingAddressSearchViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyBillingAddressSearchViewModel.AddressEntry;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.WordUtils;
import org.springframework.stereotype.Service;

/**
 * Builds the window in which a bill picks an address of the bill-to address book.
 *
 * @since 2026-12-29
 */
@Service
public class OnThirdPartyBillingAddressSearchViewModelAssembler {

    private static final int PAGE_SIZE = 20;

    private final Billing3rdPartyAddressDao addresses;

    public OnThirdPartyBillingAddressSearchViewModelAssembler(Billing3rdPartyAddressDao addresses) {
        this.addresses = addresses;
    }

    /**
     * One page of the addresses found.
     *
     * @param param      the field of the bill that gets the address
     * @param keyword    what the column begins with: an empty text finds every address, {@code null} means no search yet
     * @param searchMode the column to search
     * @param start      how many addresses come before this page, or {@code null} for none
     */
    public OnThirdPartyBillingAddressSearchViewModel assemble(String param, String keyword, String searchMode, Integer start) {
        if (keyword == null) {
            return new OnThirdPartyBillingAddressSearchViewModel(param, null, searchMode, List.of(), null, null);
        }
        int offset = start == null ? 0 : Math.max(0, start);
        List<AddressEntry> found = addresses.findAddresses(searchMode, "company_name", keyword, String.valueOf(offset), String.valueOf(PAGE_SIZE))
                .stream().map(OnThirdPartyBillingAddressSearchViewModelAssembler::entry).toList();
        return new OnThirdPartyBillingAddressSearchViewModel(param, keyword, searchMode, found,
                offset == 0 ? null : Math.max(0, offset - PAGE_SIZE), found.size() < PAGE_SIZE ? null : offset + PAGE_SIZE);
    }

    private static AddressEntry entry(Billing3rdPartyAddress address) {
        return new AddressEntry(address.getAttention(), WordUtils.capitalizeFully(address.getCompanyName()),
                WordUtils.capitalizeFully(address.getAddress()), address.getCity(), address.getPostalCode(), address.getTelephone(),
                billTo(address));
    }

    /** The address as the bill prints it, without the lines that would be empty. */
    private static String billTo(Billing3rdPartyAddress address) {
        String place = Stream.of(address.getCity(), address.getProvince(), address.getPostalCode())
                .filter(StringUtils::isNotEmpty).collect(Collectors.joining(" "));
        return Stream.of(address.getAttention(), address.getCompanyName(), address.getAddress(), place, address.getTelephone(), address.getFax())
                .filter(StringUtils::isNotEmpty).map(line -> line + "\n").collect(Collectors.joining());
    }
}
