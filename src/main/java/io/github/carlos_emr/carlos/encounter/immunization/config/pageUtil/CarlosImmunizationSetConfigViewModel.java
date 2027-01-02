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
 * View model for the new immunization set grid editor ({@code CreateImmunizationSetConfig.jsp}).
 *
 * @param setName    String display name of the new set
 * @param cols       int total columns including the vaccine name column
 * @param rows       int total rows including the column heading row
 * @param rowIndices List of row indices from {@code 0} to {@code rows - 1}
 * @param colIndices List of column indices from {@code 0} to {@code cols - 1}
 * @since 2026-12-31
 */
public record CarlosImmunizationSetConfigViewModel(
        String setName,
        int cols,
        int rows,
        List<Integer> rowIndices,
        List<Integer> colIndices) {

    public CarlosImmunizationSetConfigViewModel {
        rowIndices = List.copyOf(rowIndices);
        colIndices = List.copyOf(colIndices);
    }
}
