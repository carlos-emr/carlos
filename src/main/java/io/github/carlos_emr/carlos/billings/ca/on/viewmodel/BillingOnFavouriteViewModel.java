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

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;

/**
 * What the window of the billing favourites ({@code billingONfavourite.jsp}) shows.
 *
 * @param messageName  the favourite that the message names, empty for none
 * @param searchedName the name of the last search, which can be saved; null when a name has to be searched first
 * @param newName      whether the search has found no such favourite, so that Save adds it
 * @param services     one entry for each row of the page
 * @param names        the favourites that can be chosen
 * @since 2026-04-25
 */
public record BillingOnFavouriteViewModel(String messageKey, String messageName, String messageLevel,
                                          String searchedName, boolean newName, String name,
                                          List<ServiceLine> services, List<String> diagnoses, List<String> names) {
}
