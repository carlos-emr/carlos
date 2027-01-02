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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosNewFlowsheetViewModel.Settings;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Assembles {@link CarlosNewFlowsheetViewModel} for {@code adminFlowsheet/NewFlowsheet.jsp}.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosNewFlowsheetViewModelAssembler {

    private static final String CREATE_ACTION = "/encounter/oscarMeasurements/adminFlowsheet/CreateFlowsheet";

    private static final Settings VALIDATION_MESSAGES = new Settings(
            "Display Name can not be blank.",
            "Dxcode Triggers can not be blank.",
            "Warning colour can not be blank.",
            "Recommendation Colour can not be blank.");

    /**
     * Builds the view model for rendering the new-flowsheet form or its creation confirmation.
     *
     * @param request              HttpServletRequest current request
     * @param createdFlowsheetName display name of the newly created flowsheet, or {@code null}
     * @param errorMessage         validation error message, or {@code null}
     * @return CarlosNewFlowsheetViewModel immutable view model
     */
    public CarlosNewFlowsheetViewModel assemble(
            HttpServletRequest request, String createdFlowsheetName, String errorMessage) {
        String created = StringUtils.defaultString(createdFlowsheetName);
        String error = StringUtils.defaultString(errorMessage);
        String token = created.isEmpty()
                ? FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null)
                : "";
        return new CarlosNewFlowsheetViewModel(
                created,
                error,
                CREATE_ACTION,
                FormSubmissionGuard.PARAMETER,
                token,
                VALIDATION_MESSAGES);
    }
}
