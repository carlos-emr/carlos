/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;
import java.util.Objects;

/**
 * The fields of the window of the billing favourites. The three lists have one text for each row of the page.
 *
 * @param searchedName the name of the last search. A save is refused when the user has typed another name since
 * @param serviceAt    the share of the fee that is billed, empty for the whole fee
 * @since 2026-12-29
 */
public record BillingFavouriteForm(String searchedName, String name, List<String> serviceCode, List<String> serviceUnit,
                                   List<String> serviceAt, String dx, String dx1, String dx2) {

    public BillingFavouriteForm {
        name = Objects.toString(name, "");
        serviceCode = Objects.requireNonNullElse(serviceCode, List.of());
        serviceUnit = Objects.requireNonNullElse(serviceUnit, List.of());
        serviceAt = Objects.requireNonNullElse(serviceAt, List.of());
        dx = Objects.toString(dx, "");
        dx1 = Objects.toString(dx1, "");
        dx2 = Objects.toString(dx2, "");
    }
}
