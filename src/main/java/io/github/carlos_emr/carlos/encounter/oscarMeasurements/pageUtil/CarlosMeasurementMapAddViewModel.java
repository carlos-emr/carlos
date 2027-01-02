/**
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable view model for mapping an unmapped identifier code to a LOINC code.
 *
 * @param selectedIdentifier currently selected unmapped identifier value
 * @param searchString search filter applied to LOINC code names
 * @param unmappedOptions selectable unmapped lab codes
 * @param loincOptions selectable LOINC codes matching {@code searchString}
 * @param outcome write result ({@code success}, {@code failure}, {@code failedcheck}), or {@code null}
 * @since 2027-01-01
 */
public record CarlosMeasurementMapAddViewModel(
        String selectedIdentifier,
        String searchString,
        List<OptionItem> unmappedOptions,
        List<OptionItem> loincOptions,
        String outcome) {

    public CarlosMeasurementMapAddViewModel {
        unmappedOptions = List.copyOf(unmappedOptions);
        loincOptions = List.copyOf(loincOptions);
    }

    /**
     * One dropdown option for an unmapped code or LOINC code.
     *
     * @param value submitted option value
     * @param label visible option label
     * @param selected whether this option is preselected
     */
    public record OptionItem(String value, String label, boolean selected) {
    }
}
