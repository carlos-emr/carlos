/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from dxResearchUpdate2Action.java.
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import io.github.carlos_emr.carlos.app.mvc.form.Label;

/**
 * What the registry page sends to change one diagnosis.
 *
 * @param did       the number of the diagnosis in the registry
 * @param status    {@code C} to resolve it, {@code D} to delete it, empty to leave its status
 * @param startdate the day on which it began; the year or the month alone is enough
 * @since 2026-12-29
 */
public record DxResearchUpdateForm(
        @Label("oscarResearch.oscarDxResearch.dxResearch.msgDiagnosis") @NotNull(message = "errors.required")
        @Min(value = 1, message = "errors.invalid") Integer did,
        @Label("billing.patient") @NotNull(message = "errors.required") @Min(value = 1, message = "errors.invalid")
        Integer demographicNo,
        @Label("SelectReason.table.provider") @Pattern(regexp = "\\d*", message = "errors.invalid") String providerNo,
        String status,
        String startdate) {
}
