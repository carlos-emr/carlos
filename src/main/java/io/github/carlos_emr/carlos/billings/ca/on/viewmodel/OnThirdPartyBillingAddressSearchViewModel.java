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
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

/**
 * Immutable view model for {@code billing/CA/ON/onSearch3rdBillAddr.jsp}, the window in which a bill picks an address of
 * the bill-to address book.
 *
 * @param param          the field of the bill that gets the address: the id of an element, or a path such as
 *                       {@code document.forms[1].elements['billTo'].value}
 * @param keyword        what was searched, or {@code null} before a search
 * @param addresses      one page of the result
 * @param previousOffset where the page before this one starts, or {@code null} on the first page
 * @param nextOffset     where the next page starts, or {@code null} on the last page
 * @since 2026-04-25
 */
public record OnThirdPartyBillingAddressSearchViewModel(String param, String keyword, String searchMode,
        List<AddressEntry> addresses, Integer previousOffset, Integer nextOffset) {

    /** One address of the result. {@code billTo} is the text that goes into the bill. */
    public record AddressEntry(String attention, String companyName, String address, String city, String postcode,
            String telephone, String billTo) {
    }
}
