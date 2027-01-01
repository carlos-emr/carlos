/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Prepared view model for {@code report/reportonbilledvisitprovider.jsp}.
 *
 * @param canManage     whether the viewer may administer provider roles
 * @param updateLabel   localized label for each row's update submit button
 * @param newRows       providers without an existing role row
 * @param confirmedRows existing provider role rows
 * @since 2027-01-01
 */
public record ReportProviderRolesViewModel(
        boolean canManage,
        String updateLabel,
        List<NewProviderRow> newRows,
        List<ConfirmedProviderRow> confirmedRows) {

    public ReportProviderRolesViewModel {
        newRows = List.copyOf(newRows);
        confirmedRows = List.copyOf(confirmedRows);
    }

    /**
     * One selectable clinical role choice for a radio button or select option.
     *
     * @param value    stored role name
     * @param label    localized display label
     * @param selected whether the choice is preselected
     * @param disabled whether the viewer may not assign this choice
     */
    public record RoleChoice(String value, String label, boolean selected, boolean disabled) {
    }

    /**
     * A provider that has no assigned role row yet.
     *
     * @param providerNo provider identifier
     * @param firstName  provider first name
     * @param lastName   provider last name
     * @param shaded     whether the row uses the alternating background
     * @param choices    the five clinical role radio choices
     */
    public record NewProviderRow(
            String providerNo,
            String firstName,
            String lastName,
            boolean shaded,
            List<RoleChoice> choices) {

        public NewProviderRow {
            choices = List.copyOf(choices);
        }
    }

    /**
     * An existing provider role row that may be updated.
     *
     * @param formName   unique form identifier for the row
     * @param selectorId DOM id linking the screen-reader label to the select control
     * @param providerNo provider identifier
     * @param firstName  provider first name
     * @param lastName   provider last name
     * @param shaded     whether the row uses the alternating background
     * @param canUpdate  whether the viewer may submit an update for this row
     * @param options    the five clinical role select options
     */
    public record ConfirmedProviderRow(
            String formName,
            String selectorId,
            String providerNo,
            String firstName,
            String lastName,
            boolean shaded,
            boolean canUpdate,
            List<RoleChoice> options) {

        public ConfirmedProviderRow {
            options = List.copyOf(options);
        }
    }
}
