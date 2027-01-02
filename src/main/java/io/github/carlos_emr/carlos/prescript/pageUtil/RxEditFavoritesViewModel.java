/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code EditFavorites2.jsp} under both {@code /rx} and {@code /carlosrx}.
 *
 * @param sessionValid whether the request has a valid authorized {@code RxSessionBean}
 * @param demographicNo authorized patient demographic number
 * @param chartContext optional originating chart program context token
 * @param favoriteGroupsUrl URL to the favourite groups page
 * @param searchDrugUrl URL returning to drug search
 * @param deleteFavoriteAction POST action URL for deleting a favourite
 * @param favorites immutable list of editable favourite rows
 * @param settings JSON-serialized settings consumed by {@code /js/rx/editFavorites.js}
 * @since 2027-01-01
 */
public record RxEditFavoritesViewModel(
        boolean sessionValid,
        int demographicNo,
        String chartContext,
        String favoriteGroupsUrl,
        String searchDrugUrl,
        String deleteFavoriteAction,
        List<FavoriteRow> favorites,
        Settings settings) {

    public RxEditFavoritesViewModel {
        favorites = favorites == null ? List.of() : List.copyOf(favorites);
    }

    /**
     * One selectable dropdown option.
     *
     * @param value option value attribute
     * @param label visible option label text
     * @param selected whether this option is preselected
     */
    public record OptionItem(String value, String label, boolean selected) {
    }

    /**
     * One editable favourite template row.
     *
     * @param favoriteId database identifier of the favourite
     * @param favoriteName display/edit name of the favourite
     * @param custom whether the favourite uses the custom drug name editor
     * @param brandName brand name for catalogued drugs
     * @param genericName generic name for catalogued drugs
     * @param customName custom drug name text
     * @param takeMin formatted minimum dose string
     * @param takeMax formatted maximum dose string
     * @param frequencyOptions selectable frequency codes including any uncatalogued saved value
     * @param duration duration numeric text
     * @param durationUnitOptions duration unit choices preserving any non-standard saved unit
     * @param quantityWithUnit combined quantity and dispensing unit text
     * @param hasDispenseUnit whether a dispensing unit is recorded
     * @param recordedRepeat recorded repeat count text, or empty string when absent
     * @param nosubs whether no-substitution is checked
     * @param prn whether PRN is checked
     * @param customInstr whether custom instructions is checked
     * @param special trimmed special instructions text
     */
    public record FavoriteRow(
            int favoriteId,
            String favoriteName,
            boolean custom,
            String brandName,
            String genericName,
            String customName,
            String takeMin,
            String takeMax,
            List<OptionItem> frequencyOptions,
            String duration,
            List<OptionItem> durationUnitOptions,
            String quantityWithUnit,
            boolean hasDispenseUnit,
            String recordedRepeat,
            boolean nosubs,
            boolean prn,
            boolean customInstr,
            String special) {

        public FavoriteRow {
            frequencyOptions = frequencyOptions == null ? List.of() : List.copyOf(frequencyOptions);
            durationUnitOptions = durationUnitOptions == null ? List.of() : List.copyOf(durationUnitOptions);
        }
    }

    /**
     * Client-side configuration and localized messages for {@code editFavorites.js}.
     *
     * @param saveUrl POST endpoint saving one favourite row
     * @param searchDrugUrl return navigation URL for the back button
     * @param validateDuration whether non-numeric duration is rejected client-side
     * @param nameRequired alert text when favourite name is blank
     * @param takeMinInvalid alert text when minimum dose is invalid
     * @param takeMaxInvalid alert text when maximum dose is invalid
     * @param durationInvalid alert text when duration is invalid
     * @param quantityInvalid alert text when quantity is blank
     * @param repeatInvalid alert text when repeat count is invalid
     * @param serverErrorPrefix prefix before HTTP status code on non-204 responses
     * @param saveFailed alert text on network or body-read failure
     * @param confirmDeletePrefix prefix before favourite name in deletion confirmation
     */
    public record Settings(
            String saveUrl,
            String searchDrugUrl,
            boolean validateDuration,
            String nameRequired,
            String takeMinInvalid,
            String takeMaxInvalid,
            String durationInvalid,
            String quantityInvalid,
            String repeatInvalid,
            String serverErrorPrefix,
            String saveFailed,
            String confirmDeletePrefix) {
    }
}
