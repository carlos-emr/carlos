/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026.
 * The checks and the changes of a favourite come from BillingOnLookupService.java.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFavouriteDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingFavouriteForm;

/**
 * The billing favourites. The clinic has one list, and every biller may change all of it. A row keeps the provider who
 * changed it last.
 *
 * @since 2026-12-29
 */
@Service
@Transactional
public class BillingFavouriteService {

    private final BillingONFavouriteDao favourites;

    public BillingFavouriteService(BillingONFavouriteDao favourites) {
        this.favourites = favourites;
    }

    /** The favourites in use, by name. */
    @Transactional(readOnly = true)
    public List<BillingONFavourite> findCurrent() {
        return favourites.findCurrent().stream().sorted(BillingONFavourite.NAME_COMPARATOR).toList();
    }

    @Transactional(readOnly = true)
    public Optional<BillingONFavourite> find(String name) {
        return inUse(name).stream().findFirst();
    }

    /** Changes a favourite that the search has found. */
    public FavouriteResult save(BillingFavouriteForm form, String providerNo) {
        if (!isSearched(form)) {
            return refuseUnsearched(form.name());
        }
        List<BillingONFavourite> rows = inUse(form.name());
        if (rows.isEmpty()) {
            return notFound(form.name());
        }
        String content = contentOf(form).toStoredText();
        for (BillingONFavourite row : rows) {
            row.setServiceDx(content);
            row.setProviderNo(providerNo);
            favourites.merge(row);
        }
        return new FavouriteResult("billing.billingOnFavourite.msgUpdated", "success", form.name());
    }

    /** Adds a favourite under a name that the search has not found. A repeated request adds nothing. */
    public FavouriteResult add(BillingFavouriteForm form, String providerNo) {
        if (!isSearched(form) || !inUse(form.name()).isEmpty()) {
            return refuseUnsearched(form.name());
        }
        BillingONFavourite row = new BillingONFavourite();
        row.setName(form.name());
        row.setServiceDx(contentOf(form).toStoredText());
        row.setProviderNo(providerNo);
        row.setTimestamp(new Date());
        favourites.persist(row);
        return new FavouriteResult("billing.billingOnFavourite.msgAdded", "success", form.name());
    }

    public FavouriteResult delete(String name, String providerNo) {
        if (name.isEmpty()) {
            return new FavouriteResult("billing.billingOnFavourite.msgNothingToDelete", "warning", "");
        }
        List<BillingONFavourite> rows = inUse(name);
        if (rows.isEmpty()) {
            return notFound(name);
        }
        for (BillingONFavourite row : rows) {
            row.setDeleted(1);
            row.setProviderNo(providerNo);
            favourites.merge(row);
        }
        return new FavouriteResult("billing.billingOnFavourite.msgDeleted", "success", name);
    }

    private List<BillingONFavourite> inUse(String name) {
        return favourites.findByName(name).stream().filter(row -> row.getDeleted() != 1).toList();
    }

    private static boolean isSearched(BillingFavouriteForm form) {
        return !form.name().isEmpty() && form.name().equals(form.searchedName());
    }

    private static FavouriteResult refuseUnsearched(String name) {
        return new FavouriteResult(name.isEmpty() ? "billing.billingOnFavourite.msgNotSaveSearchFirst"
                : "billing.billingOnFavourite.msgNotSaveNameChanged", "warning", name);
    }

    private static FavouriteResult notFound(String name) {
        return new FavouriteResult("billing.billingOnFavourite.msgNotFound", "warning", name);
    }

    private static BillingFavourite contentOf(BillingFavouriteForm form) {
        List<ServiceLine> services = new ArrayList<>();
        for (int row = 0; row < form.serviceCode().size(); row++) {
            String code = form.serviceCode().get(row);
            if (code.length() == BillingFavourite.CODE_LENGTH) {
                String at = oneIfEmpty(form.serviceAt(), row);
                services.add(new ServiceLine(code, oneIfEmpty(form.serviceUnit(), row), at.startsWith(".") ? "0" + at : at));
            }
        }
        List<String> diagnoses = Stream.of(form.dx(), form.dx1(), form.dx2())
                .filter(diagnosis -> diagnosis.length() == BillingFavourite.DIAGNOSIS_LENGTH).toList();
        return new BillingFavourite(services, diagnoses);
    }

    private static String oneIfEmpty(List<String> values, int row) {
        return row < values.size() && !values.get(row).isEmpty() ? values.get(row) : "1";
    }

    /**
     * What the page says after a change or a refusal.
     *
     * @param name the favourite that the message names, empty for none
     */
    public record FavouriteResult(String messageKey, String messageLevel, String name) {
    }
}
