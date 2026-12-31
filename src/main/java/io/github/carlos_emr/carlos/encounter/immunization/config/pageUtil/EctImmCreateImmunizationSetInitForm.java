/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.form.WholeNumber;

import jakarta.validation.constraints.NotBlank;

/**
 * The name of a new immunization set and the size of its table.
 *
 * <p>The two numbers are texts, because a person who enters none reads a sentence made for that field.</p>
 *
 * @since 2026-12-29
 */
public record EctImmCreateImmunizationSetInitForm(
        @NotBlank(message = "Error.setName.missing")
        String setName,

        @NotBlank(message = "Error.numRows.missing")
        @WholeNumber(message = "Error.numRows.non.numeric")
        @WholeNumber(min = 1, message = "Error.numRows.below.zero")
        String numRows,

        @NotBlank(message = "Error.numCols.missing")
        @WholeNumber(message = "Error.numCols.non.numeric")
        @WholeNumber(min = 1, message = "Error.numCols.below.zero")
        String numCols) {
}
