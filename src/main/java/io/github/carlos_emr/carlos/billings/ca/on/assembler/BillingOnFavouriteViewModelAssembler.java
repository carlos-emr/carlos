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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService.FavouriteResult;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;

/**
 * Prepares the window of the billing favourites: before a search, for the name that was searched, and after a change.
 *
 * @since 2026-04-25
 */
@Service
public class BillingOnFavouriteViewModelAssembler {

    private static final BillingFavourite NO_CONTENT = new BillingFavourite(List.of(), List.of());

    private final BillingFavouriteService favourites;

    public BillingOnFavouriteViewModelAssembler(BillingFavouriteService favourites) {
        this.favourites = favourites;
    }

    public BillingOnFavouriteViewModel beforeSearch() {
        return page("billing.billingOnFavourite.msgTypeToSearch", "", "info", null, false, "", NO_CONTENT);
    }

    /** Shows the favourite with this name, or empty fields for a new one. */
    public BillingOnFavouriteViewModel search(String name) {
        if (name.isEmpty()) {
            return page("billing.billingOnFavourite.msgPleaseTypeName", "", "warning", null, false, "", NO_CONTENT);
        }
        Optional<BillingONFavourite> found = favourites.find(name);
        if (found.isEmpty()) {
            return page("billing.billingOnFavourite.msgIsNewName", "", "info", name, true, name, NO_CONTENT);
        }
        // The database does not tell upper from lower case, so the stored name can differ from the typed one.
        String storedName = found.get().getName();
        BillingFavourite content = BillingFavourite.parse(Objects.toString(found.get().getServiceDx(), ""));
        return page("billing.billingOnFavourite.msgCanEdit", "", "info", storedName, false, storedName, content);
    }

    public BillingOnFavouriteViewModel afterChange(FavouriteResult result) {
        return page(result.messageKey(), result.name(), result.messageLevel(), null, false, result.name(), NO_CONTENT);
    }

    private BillingOnFavouriteViewModel page(String messageKey, String messageName, String messageLevel,
                                             String searchedName, boolean newName, String name,
                                             BillingFavourite content) {
        List<ServiceLine> rows = new ArrayList<>(content.services());
        while (rows.size() < BillingOnConstants.FIELD_SERVICE_NUM) {
            rows.add(new ServiceLine("", "", ""));
        }
        List<String> names = favourites.findCurrent().stream().map(BillingONFavourite::getName).toList();
        return new BillingOnFavouriteViewModel(messageKey, messageName, messageLevel, searchedName, newName, name,
                rows, content.diagnoses(), names);
    }
}
