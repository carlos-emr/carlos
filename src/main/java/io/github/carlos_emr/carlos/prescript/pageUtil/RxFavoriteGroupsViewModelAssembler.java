/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.managers.RxFavoriteGroupService;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds {@link RxFavoriteGroupsViewModel} from {@link RxFavoriteGroupService.View} with properly
 * encoded action and return URLs preserving any originating chart program context.
 *
 * @since 2027-01-01
 */
public final class RxFavoriteGroupsViewModelAssembler {

    private RxFavoriteGroupsViewModelAssembler() {
    }

    /**
     * Assembles the favourite groups view model.
     *
     * @param contextPath String servlet context path
     * @param basePath String route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @param patient int authorized demographic number
     * @param chartContext String optional chart program context token
     * @param submission String one-time form submission token
     * @param errorKey String optional resource bundle error key
     * @param view RxFavoriteGroupService.View provider groups and favourites
     * @return RxFavoriteGroupsViewModel immutable display state
     */
    public static RxFavoriteGroupsViewModel assemble(String contextPath, String basePath, int patient,
            String chartContext, String submission, String errorKey, RxFavoriteGroupService.View view) {
        boolean carlosRx = "/carlosrx".equals(basePath);
        String targetChart = carlosRx ? chartContext : null;
        String prescribePath = carlosRx ? "/carlosrx/prescribe" : "/rx/choosePatient";
        String backUrl = contextPath + LocalAddress.of(prescribePath)
                .with("demographicNo", patient)
                .withOptional("chartContext", targetChart);

        String createAction = action(contextPath, basePath + "/createFavoriteGroup", targetChart);
        String renameAction = action(contextPath, basePath + "/renameFavoriteGroup", targetChart);
        String moveUpAction = action(contextPath, basePath + "/moveFavoriteGroupUp", targetChart);
        String moveDownAction = action(contextPath, basePath + "/moveFavoriteGroupDown", targetChart);
        String deleteAction = action(contextPath, basePath + "/deleteFavoriteGroup", targetChart);
        String assignAction = action(contextPath, basePath + "/assignFavoriteGroups", targetChart);

        List<RxFavoriteGroupService.Group> rawGroups = view == null ? List.of() : view.groups();
        List<RxFavoriteGroupService.Favorite> rawFavorites = view == null ? List.of() : view.favorites();

        List<RxFavoriteGroupsViewModel.GroupSection> groups = new ArrayList<>(rawGroups.size());
        for (RxFavoriteGroupService.Group group : rawGroups) {
            List<RxFavoriteGroupsViewModel.FavoriteLink> links = rawFavorites.stream()
                    .filter(favorite -> favorite.groupIds().contains(group.id()))
                    .map(favorite -> link(contextPath, prescribePath, patient, targetChart, favorite))
                    .toList();
            groups.add(new RxFavoriteGroupsViewModel.GroupSection(group.id(), group.name(), links));
        }

        List<RxFavoriteGroupsViewModel.FavoriteLink> ungrouped = rawFavorites.stream()
                .filter(favorite -> favorite.groupIds().isEmpty())
                .map(favorite -> link(contextPath, prescribePath, patient, targetChart, favorite))
                .toList();

        List<RxFavoriteGroupsViewModel.AssignmentRow> assignments = rawFavorites.stream()
                .map(favorite -> new RxFavoriteGroupsViewModel.AssignmentRow(
                        favorite.id(),
                        favorite.name(),
                        rawGroups.stream()
                                .map(group -> new RxFavoriteGroupsViewModel.GroupChoice(
                                        group.id(),
                                        group.name(),
                                        favorite.groupIds().contains(group.id())))
                                .toList()))
                .toList();

        return new RxFavoriteGroupsViewModel(
                patient,
                submission,
                errorKey,
                backUrl,
                createAction,
                renameAction,
                moveUpAction,
                moveDownAction,
                deleteAction,
                assignAction,
                groups,
                ungrouped,
                assignments);
    }

    private static String action(String contextPath, String path, String chartContext) {
        return contextPath + LocalAddress.of(path).withOptional("chartContext", chartContext);
    }

    private static RxFavoriteGroupsViewModel.FavoriteLink link(String contextPath, String prescribePath, int patient,
            String chartContext, RxFavoriteGroupService.Favorite favorite) {
        String useUrl = contextPath + LocalAddress.of(prescribePath)
                .with("demographicNo", patient)
                .withOptional("chartContext", chartContext)
                .with("usefav", true)
                .with("favid", favorite.id());
        return new RxFavoriteGroupsViewModel.FavoriteLink(favorite.id(), favorite.name(), useUrl);
    }
}
