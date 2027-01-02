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

/**
 * Immutable view model for {@code adminFlowsheet/NewFlowsheet.jsp}.
 *
 * @param createdFlowsheetName    display name when confirmation is shown, or {@code ""}
 * @param errorMessage            validation refusal message, or {@code ""}
 * @param formAction              application-relative POST action path
 * @param formSubmissionParameter hidden form submission guard parameter name
 * @param formSubmissionToken     issued one-shot guard token, or {@code ""} when confirmation is displayed
 * @param settings                client-side validation messages serialized to {@code data-settings}
 * @since 2027-01-02
 */
public record CarlosNewFlowsheetViewModel(
        String createdFlowsheetName,
        String errorMessage,
        String formAction,
        String formSubmissionParameter,
        String formSubmissionToken,
        Settings settings) {

    /**
     * Client-side validation messages for {@code carlosNewFlowsheet.js}.
     *
     * @param displayNameRequired          alert text when display name is blank
     * @param dxcodeTriggersRequired       alert text when dx triggers are blank
     * @param warningColourRequired        alert text when warning colour is blank
     * @param recommendationColourRequired alert text when recommendation colour is blank
     */
    public record Settings(
            String displayNameRequired,
            String dxcodeTriggersRequired,
            String warningColourRequired,
            String recommendationColourRequired) {
    }
}
