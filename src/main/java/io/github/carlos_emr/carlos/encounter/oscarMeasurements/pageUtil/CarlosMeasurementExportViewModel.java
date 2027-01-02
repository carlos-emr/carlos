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

/**
 * Immutable XML export view model for a measurement type and its validation rule.
 *
 * @param found whether the requested measurement type exists
 * @param requestedType trimmed requested measurement type code
 * @param typeCode stored measurement type code
 * @param typeDesc stored measurement type description
 * @param typeDisplayName stored measurement type display name
 * @param measuringInstrc stored measuring instruction
 * @param validationName validation rule name, or {@code null} when absent
 * @param maxValue validation rule maximum numeric value, or {@code null} when absent
 * @param minValue validation rule minimum numeric value, or {@code null} when absent
 * @param dateRule validation rule date flag string, or {@code null} when absent
 * @param numericRule validation rule numeric flag string, or {@code null} when absent
 * @param regularExp validation rule regular expression, or {@code null} when absent
 * @param maxLength validation rule maximum length, or {@code null} when absent
 * @param minLength validation rule minimum length, or {@code null} when absent
 * @since 2027-01-01
 */
public record CarlosMeasurementExportViewModel(
        boolean found,
        String requestedType,
        String typeCode,
        String typeDesc,
        String typeDisplayName,
        String measuringInstrc,
        String validationName,
        String maxValue,
        String minValue,
        String dateRule,
        String numericRule,
        String regularExp,
        String maxLength,
        String minLength) {

    /**
     * Creates a view model representing a missing or blank measurement type request.
     *
     * @param requestedType String trimmed requested measurement type code
     * @return CarlosMeasurementExportViewModel error view model
     */
    public static CarlosMeasurementExportViewModel missing(String requestedType) {
        return new CarlosMeasurementExportViewModel(
                false, requestedType, null, null, null, null,
                null, null, null, null, null, null, null, null);
    }
}
