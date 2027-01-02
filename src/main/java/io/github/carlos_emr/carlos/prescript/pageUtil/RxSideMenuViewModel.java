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

import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import java.util.List;

/**
 * Immutable view model for the shared Rx sidebar fragments ({@code SideLinksEditFavorites2.jsp},
 * {@code SideLinksNoEditFavorites.jsp}, and {@code SideLinksNoEditFavorites2.jsp}) under both
 * {@code /rx} and {@code /carlosrx}.
 *
 * @param authorized whether an authorized Rx or allergy patient session exists for this request
 * @param demographicNo authorized patient demographic number, or {@code 0} when unauthorized
 * @param canReadAllergy whether the caller may read active allergies for the patient
 * @param allergies immutable active allergy display view, or {@code null} when unreadable
 * @param allergyCount count of active allergies when review is complete
 * @param allergyHeadingClass CSS class name for the allergies heading
 * @param canReadResearch whether the caller may read diagnosis research entries
 * @param diseaseDescriptions resolved diagnosis descriptions to display
 * @param diseaseErrorCount number of diagnosis descriptions that could not be resolved
 * @param canReadRx whether the caller may read prescriptions and medical history
 * @param canStageFavorites whether the caller may stage favourite prescriptions
 * @param medHistoryNotes active, unlocked medical history note texts
 * @param favoriteGroups grouped favourites for the edit-links sidebar
 * @param ungroupedFavorites ungrouped favourites for the edit-links sidebar
 * @param allFavorites flat favourite list for the no-edit sidebars
 * @param hasGroups whether at least one favourite group exists
 * @param allergiesUrl relative application URL to the allergies page
 * @param favoriteGroupsUrl relative application URL to the favourite groups page
 * @param editFavoritesUrl relative application URL to the edit favourites page
 * @param copyFavoritesUrl relative application URL to the copy favourites page
 * @param chooseFavoriteBaseUrl relative application URL prefix ending with {@code favid=}
 * @since 2027-01-01
 */
public record RxSideMenuViewModel(
        boolean authorized,
        int demographicNo,
        boolean canReadAllergy,
        CarlosRxAllergyWrite.SidebarView allergies,
        int allergyCount,
        String allergyHeadingClass,
        boolean canReadResearch,
        List<String> diseaseDescriptions,
        int diseaseErrorCount,
        boolean canReadRx,
        boolean canStageFavorites,
        List<String> medHistoryNotes,
        List<FavoriteGroup> favoriteGroups,
        List<FavoriteItem> ungroupedFavorites,
        List<FavoriteItem> allFavorites,
        boolean hasGroups,
        String allergiesUrl,
        String favoriteGroupsUrl,
        String editFavoritesUrl,
        String copyFavoritesUrl,
        String chooseFavoriteBaseUrl) {

    public RxSideMenuViewModel {
        diseaseDescriptions = diseaseDescriptions == null ? List.of() : List.copyOf(diseaseDescriptions);
        medHistoryNotes = medHistoryNotes == null ? List.of() : List.copyOf(medHistoryNotes);
        favoriteGroups = favoriteGroups == null ? List.of() : List.copyOf(favoriteGroups);
        ungroupedFavorites = ungroupedFavorites == null ? List.of() : List.copyOf(ungroupedFavorites);
        allFavorites = allFavorites == null ? List.of() : List.copyOf(allFavorites);
    }

    /**
     * One favourite button entry for the sidebar.
     *
     * @param id favourite identifier
     * @param name full favourite name for tooltip and CARLOS Rx display
     * @param shortName truncated favourite name matching legacy Rx sidebar width
     */
    public record FavoriteItem(int id, String name, String shortName) {
    }

    /**
     * One collapsible favourite group in the editable sidebar.
     *
     * @param id group identifier
     * @param name group display name
     * @param items favourites belonging to this group
     */
    public record FavoriteGroup(int id, String name, List<FavoriteItem> items) {

        public FavoriteGroup {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    /**
     * Returns an empty unauthorized sidebar model so fragments render nothing when access is missing.
     *
     * @return RxSideMenuViewModel unauthorized placeholder
     */
    public static RxSideMenuViewModel unauthorized() {
        return new RxSideMenuViewModel(false, 0, false, null, 0, "PropSheetLevel1CurrentItem",
                false, List.of(), 0, false, false, List.of(), List.of(), List.of(), List.of(), false,
                "", "", "", "", "");
    }
}
