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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService.AddressSaveResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnThirdPartyAddressEditViewModel;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Properties;

import org.springframework.stereotype.Service;

/**
 * Builds the editor of the bill-to address book. Ontario and British Columbia have a page of their own for it.
 *
 * <p>The user searches a company name first. The search says whether an address of that name can be changed or a new one
 * added, and the page sends the searched name back with the form.</p>
 *
 * @since 2026-12-29
 */
@Service
public class OnThirdPartyAddressEditViewModelAssembler {

    private static final String SEARCH_FIRST = "Type in a name and search first to see if it is available.";

    private final BillingThirdPartyService addresses;

    public OnThirdPartyAddressEditViewModelAssembler(BillingThirdPartyService addresses) {
        this.addresses = addresses;
    }

    /** The editor before a name is searched. */
    public OnThirdPartyAddressEditViewModel beforeSearch() {
        return editor(SEARCH_FIRST, null, new Properties());
    }

    /**
     * The address of this company, or an empty one that can be added under the name.
     *
     * @param companyName the searched name, or {@code null} if the request has none
     */
    public OnThirdPartyAddressEditViewModel search(String companyName) {
        if (companyName == null) {
            return editor("Please type in a right name.", null, new Properties());
        }
        Properties found = addresses.get3rdAddrProp(companyName);
        if (found.getProperty("company_name", "").isEmpty()) {
            return editor("It is a NEW name. You can add it.", companyName, onlyName(companyName));
        }
        return editor("You can edit the name.", companyName, found);
    }

    /**
     * The editor after a save. What could not be saved stays in the form.
     *
     * @param request the request that sent the form
     * @param id      the address to change, or {@code null} for a new one
     */
    public OnThirdPartyAddressEditViewModel afterSave(HttpServletRequest request, Integer id, AddressSaveResult result) {
        Properties values = BillingThirdPartyService.addressValues(request);
        String companyName = values.getProperty("company_name");
        String done = id == null ? "added" : "updated";
        return switch (result) {
            case SAVED -> editor(companyName + " is " + done + ". " + SEARCH_FIRST, null, onlyName(companyName));
            case NOTHING_SEARCHED -> editor("You can NOT save the name. Please search the name first.", null, new Properties());
            case OTHER_NAME_SEARCHED -> editor("You can NOT save the name - " + companyName + ". Please search the name first.",
                    null, onlyName(companyName));
            case NOT_SAVED -> {
                if (id != null) {
                    values.setProperty("id", id.toString());
                }
                // The page shows why a phone number was refused beside its field.
                String message = request.getAttribute("phoneMessagesByInput") != null ? ""
                        : companyName + " is NOT " + done + ". Action failed! Try edit it again.";
                yield editor(message, companyName, values);
            }
        };
    }

    private OnThirdPartyAddressEditViewModel editor(String message, String searchedName, Properties values) {
        return OnThirdPartyAddressEditViewModel.builder()
                .message(message)
                .searchedName(searchedName)
                .prop(values)
                .companyOptions(addresses.get3rdAddrNameList())
                .build();
    }

    private static Properties onlyName(String companyName) {
        Properties values = new Properties();
        values.setProperty("company_name", companyName);
        return values;
    }
}
