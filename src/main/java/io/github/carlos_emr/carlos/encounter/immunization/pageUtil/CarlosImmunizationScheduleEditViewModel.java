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
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import java.util.List;

/**
 * View model for the dose editor popup ({@code ScheduleEdit.jsp}).
 *
 * @param hasHeaderPatient   boolean true when a patient was passed for the header bar
 * @param patientLastName    String patient surname when present
 * @param patientFirstName   String patient given name when present
 * @param patientSex         String patient sex when present
 * @param patientAge         String patient age when present
 * @param node               String target field prefix in the opener schedule form
 * @param immName            String immunization label shown at the top of the editor
 * @param loggedInProviderNo String default provider number for newly recorded doses
 * @param providers          List of active providers for the dropdown
 * @since 2026-12-31
 */
public record CarlosImmunizationScheduleEditViewModel(
        boolean hasHeaderPatient,
        String patientLastName,
        String patientFirstName,
        String patientSex,
        String patientAge,
        String node,
        String immName,
        String loggedInProviderNo,
        List<ProviderOption> providers) {

    public CarlosImmunizationScheduleEditViewModel {
        providers = List.copyOf(providers);
    }

    /**
     * One active provider entry for the "given by" selector.
     *
     * @param value String provider number
     * @param label String provider display name ({@code Last, First})
     */
    public record ProviderOption(String value, String label) {
    }
}
