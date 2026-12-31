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
 * The fields come from billingONfavourite.jsp.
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
