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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Map;

/**
 * View model for {@code FlowsheetAdd.jsp}.
 *
 * @param clinicScope String option value for clinic scope
 * @param providerScope String option value for provider scope
 * @param patientScope String option value for patient scope
 * @param clinicSelected boolean true when clinic scope should be preselected
 * @param providerSelected boolean true when provider scope (in either stored spelling) should be preselected
 * @param patientSelected boolean true when patient scope should be preselected
 * @param settings Map&lt;String, Object&gt; JSON settings consumed by {@code carlosFlowsheetAdd.js}
 * @since 2027-01-02
 */
public record CarlosFlowsheetEditorAddViewModel(
        String clinicScope,
        String providerScope,
        String patientScope,
        boolean clinicSelected,
        boolean providerSelected,
        boolean patientSelected,
        Map<String, Object> settings) {
}
