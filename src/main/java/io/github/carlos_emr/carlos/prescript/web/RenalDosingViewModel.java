/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/RenalDosing.jsp}.
 *
 * @param divId String target container DOM id for refresh requests
 * @param atcCode String ATC code for the medication being reviewed
 * @param equated boolean {@code true} when Cockcroft-Gault clearance could be calculated and highlighted
 * @param undatedCreatinine boolean {@code true} when an undated creatinine lab result was present
 * @param female boolean {@code true} when the female adjustment factor applies
 * @param clcrMissing boolean {@code true} when clearance should show N/A
 * @param clcrDisplay String formatted clearance value when not missing
 * @param ageMissing boolean {@code true} when age should show N/A
 * @param ageDisplay String age value in years when not missing
 * @param weightMissing boolean {@code true} when weight should show N/A
 * @param weightDisplay String formatted weight value in kg when not missing
 * @param creatinineMissing boolean {@code true} when serum creatinine should show N/A
 * @param creatinineDisplay String formatted serum creatinine value in umol/L when not missing
 * @param weightDateText String formatted date of last weight measurement
 * @param creatinineDateText String formatted date of selected creatinine observation
 * @param demographicNo String patient demographic number for the measurements popup link
 * @param moreInfo String additional clinical dosing guidance text
 * @param doses List of clearance band recommendations
 * @since 2027-01-01
 */
public record RenalDosingViewModel(
        String divId,
        String atcCode,
        boolean equated,
        boolean undatedCreatinine,
        boolean female,
        boolean clcrMissing,
        String clcrDisplay,
        boolean ageMissing,
        String ageDisplay,
        boolean weightMissing,
        String weightDisplay,
        boolean creatinineMissing,
        String creatinineDisplay,
        String weightDateText,
        String creatinineDateText,
        String demographicNo,
        String moreInfo,
        List<DoseRow> doses) {

    public RenalDosingViewModel {
        doses = List.copyOf(doses);
    }

    /**
     * One creatinine clearance range row in the dosing recommendation table.
     *
     * @param clcrRange String clearance range label
     * @param recommendation String dosing recommendation text
     * @param selected boolean {@code true} when the patient's clearance falls in this range
     */
    public record DoseRow(String clcrRange, String recommendation, boolean selected) {
    }
}
