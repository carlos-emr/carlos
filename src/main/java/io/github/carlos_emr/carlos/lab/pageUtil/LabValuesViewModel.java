/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CA/ON/labValues.jsp}.
 *
 * @since 2027-01-01
 */
public record LabValuesViewModel(
        boolean validDemographic,
        String patientName,
        String sex,
        String dateOfBirth,
        String age,
        boolean incompleteHistory,
        boolean emptyHistory,
        String plotUrl,
        List<Row> rows) {

    /** Creates an immutable view model. */
    public LabValuesViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** One historical test result row. */
    public record Row(
            String lineClass,
            String testName,
            String result,
            String abn,
            String range,
            String units,
            String collectionDate) {
    }
}
