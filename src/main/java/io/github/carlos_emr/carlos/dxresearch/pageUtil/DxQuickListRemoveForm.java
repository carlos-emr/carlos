/**
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 * Derived from DxQuickListController.java.
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import io.github.carlos_emr.carlos.app.mvc.form.Label;

/**
 * What the editor of a quick list sends to remove marked diagnoses.
 *
 * @param quickListName  the name of the quick list to change
 * @param quickListItems the marked lines, each a coding system, a comma and a code; {@code null} if none is marked
 * @since 2027-01-01
 */
public record DxQuickListRemoveForm(
        @Label("oscarResearch.oscarDxResearch.quickList") @NotNull(message = "errors.required")
        @Pattern(regexp = "[^\\p{Cntrl}]{1,100}", message = "errors.invalid") String quickListName,
        List<String> quickListItems) {

    /** The marked lines to remove, empty when none is marked. */
    public List<@Valid CodedDiagnosis> getItems() {
        return quickListItems == null ? List.of() : CodedDiagnosis.of(quickListItems);
    }
}
