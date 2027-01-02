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

import java.util.List;

/**
 * Immutable view model for {@code FavoriteGroups.jsp} under both {@code /rx} and {@code /carlosrx}.
 *
 * @param patient authorized patient demographic number
 * @param submission one-time form submission guard token
 * @param errorKey optional resource bundle message key describing a refused mutation
 * @param backUrl link returning to the prescribing screen
 * @param createAction POST URL for creating a group
 * @param renameAction POST URL for renaming a group
 * @param moveUpAction POST URL for moving a group up
 * @param moveDownAction POST URL for moving a group down
 * @param deleteAction POST URL for deleting a group
 * @param assignAction POST URL for assigning a favourite to groups
 * @param groups ordered favourite group sections
 * @param ungrouped favourites not assigned to any group
 * @param assignments per-favourite group assignment rows
 * @since 2027-01-01
 */
public record RxFavoriteGroupsViewModel(
        int patient,
        String submission,
        String errorKey,
        String backUrl,
        String createAction,
        String renameAction,
        String moveUpAction,
        String moveDownAction,
        String deleteAction,
        String assignAction,
        List<GroupSection> groups,
        List<FavoriteLink> ungrouped,
        List<AssignmentRow> assignments) {

    public RxFavoriteGroupsViewModel {
        groups = groups == null ? List.of() : List.copyOf(groups);
        ungrouped = ungrouped == null ? List.of() : List.copyOf(ungrouped);
        assignments = assignments == null ? List.of() : List.copyOf(assignments);
    }

    /**
     * One favourite link within a group or ungrouped section.
     *
     * @param id favourite database identifier
     * @param name favourite display name
     * @param useUrl URL staging this favourite for the patient
     */
    public record FavoriteLink(int id, String name, String useUrl) {
    }

    /**
     * One group section containing its assigned favourite links.
     *
     * @param id group identifier
     * @param name group display name
     * @param favorites favourites assigned to this group
     */
    public record GroupSection(int id, String name, List<FavoriteLink> favorites) {

        public GroupSection {
            favorites = favorites == null ? List.of() : List.copyOf(favorites);
        }
    }

    /**
     * One checkbox choice inside a favourite's group assignment fieldset.
     *
     * @param id group identifier
     * @param name group display name
     * @param checked whether the favourite currently belongs to this group
     */
    public record GroupChoice(int id, String name, boolean checked) {
    }

    /**
     * One favourite's group assignment form model.
     *
     * @param id favourite identifier
     * @param name favourite display name
     * @param choices all provider groups with membership flags
     */
    public record AssignmentRow(int id, String name, List<GroupChoice> choices) {

        public AssignmentRow {
            choices = choices == null ? List.of() : List.copyOf(choices);
        }
    }
}
