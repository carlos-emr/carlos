/*
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable view model for {@code CopyFavorites2.jsp} under both {@code /rx} and {@code /carlosrx}.
 *
 * @param sessionValid whether the request has a valid authorized {@code RxSessionBean}
 * @param demographicNo authorized patient demographic number
 * @param copyProviderNo currently selected sharing provider number, or empty string
 * @param shareFavorites whether the signed-in provider shares favourites
 * @param copiedFavoritesCount number of favourites copied in the preceding POST, or {@code null}
 * @param providers selectable providers sharing favourites (excluding the signed-in provider)
 * @param favorites favourites offered by the selected provider
 * @param searchDrugUrl URL returning to drug search for this patient
 * @param copyFavoriteAction form action URL for selecting a source provider
 * @param saveSharingAction form action URL for saving sharing preference
 * @param copySelectedAction form action URL for copying selected favourites
 * @since 2027-01-01
 */
public record CopyFavoritesViewModel(
        boolean sessionValid,
        int demographicNo,
        String copyProviderNo,
        boolean shareFavorites,
        Integer copiedFavoritesCount,
        List<ProviderOption> providers,
        List<FavoriteRow> favorites,
        String searchDrugUrl,
        String copyFavoriteAction,
        String saveSharingAction,
        String copySelectedAction) {

    public CopyFavoritesViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
        favorites = favorites == null ? List.of() : List.copyOf(favorites);
    }

    /**
     * One selectable provider option.
     *
     * @param providerNo provider number value
     * @param formattedName formatted provider display name
     * @param selected whether this provider is currently selected
     */
    public record ProviderOption(String providerNo, String formattedName, boolean selected) {
    }

    /**
     * One copyable favourite row with doses already formatted via {@code DoseText}.
     *
     * @param id favourite database identifier
     * @param favoriteName display name of the favourite template
     * @param drugName brand name or custom drug name when brand name is blank
     * @param genericName generic drug name
     * @param takeMin minimum dose text without trailing float zeroes
     * @param takeMax maximum dose text without trailing float zeroes
     * @param instructions sig / special instruction text
     */
    public record FavoriteRow(
            int id,
            String favoriteName,
            String drugName,
            String genericName,
            String takeMin,
            String takeMax,
            String instructions) {
    }
}
