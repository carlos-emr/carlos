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
 * Immutable view model for mapping a flowsheet measurement type to a chosen LOINC code.
 *
 * @param loincCode target LOINC code
 * @param measurementOptions clinic measurement types offered for mapping
 * @since 2027-01-01
 */
public record CarlosMeasurementMapAddForLoincViewModel(
        String loincCode,
        List<MeasurementOption> measurementOptions) {

    public CarlosMeasurementMapAddForLoincViewModel {
        measurementOptions = List.copyOf(measurementOptions);
    }

    /**
     * One clinic measurement type row.
     *
     * @param value composite {@code type,FLOWSHEET,displayName} option value
     * @param displayName measurement display name
     * @param typeCode measurement type code
     */
    public record MeasurementOption(String value, String displayName, String typeCode) {
    }
}
