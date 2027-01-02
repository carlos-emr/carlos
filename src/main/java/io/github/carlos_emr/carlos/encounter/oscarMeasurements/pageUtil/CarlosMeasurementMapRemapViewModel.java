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
 * Immutable view model for remapping an existing measurement mapping row to a new LOINC code.
 *
 * @param mappingId existing mapping row identifier
 * @param identifier observation or measurement identifier code
 * @param name observation or measurement name
 * @param labType source laboratory feed type
 * @param searchString search filter applied to LOINC code names
 * @param loincOptions selectable LOINC codes matching {@code searchString}
 * @param outcome write result ({@code success}, {@code failure}, {@code failedcheck}), or {@code null}
 * @since 2027-01-01
 */
public record CarlosMeasurementMapRemapViewModel(
        String mappingId,
        String identifier,
        String name,
        String labType,
        String searchString,
        List<OptionItem> loincOptions,
        String outcome) {

    public CarlosMeasurementMapRemapViewModel {
        loincOptions = List.copyOf(loincOptions);
    }

    /**
     * One LOINC dropdown option.
     *
     * @param value LOINC code value
     * @param label visible LOINC code label
     */
    public record OptionItem(String value, String label) {
    }
}
