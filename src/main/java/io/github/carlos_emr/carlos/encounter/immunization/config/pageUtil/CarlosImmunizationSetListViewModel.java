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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.util.List;

/**
 * View model for the clinic immunization sets administration list ({@code AdministrateImmunizationSets.jsp}).
 *
 * @param deletedList   boolean true when showing archived/deleted sets
 * @param changeAction  String context-relative POST action for delete or restore
 * @param sets          List of summarized immunization sets
 * @param addNewUrl     String context-relative URL for starting a new immunization set
 * @param toggleListUrl String context-relative URL toggling between active and deleted lists
 * @since 2026-12-31
 */
public record CarlosImmunizationSetListViewModel(
        boolean deletedList,
        String changeAction,
        List<SetSummary> sets,
        String addNewUrl,
        String toggleListUrl) {

    public CarlosImmunizationSetListViewModel {
        sets = List.copyOf(sets);
    }

    /**
     * One row in the immunization sets administration table.
     *
     * @param id                  String set identifier
     * @param name                String set display name
     * @param displayUrl          String context-relative URL to preview the set grid
     * @param formattedCreateDate String creation date formatted as {@code yyyy-MM-dd}
     */
    public record SetSummary(
            String id,
            String name,
            String displayUrl,
            String formattedCreateDate) {
    }
}
