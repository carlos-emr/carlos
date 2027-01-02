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
 * View model for selecting immunization set templates ({@code ScheduleConfig.jsp}).
 *
 * @param demoNo            String canonical patient demographic number
 * @param patientLastName   String patient surname
 * @param patientFirstName  String patient given name
 * @param patientSex        String patient sex
 * @param patientAge        String patient age
 * @param cancelUrl         String context-relative URL back to the patient's schedule
 * @param createTemplateUrl String context-relative URL to manage/create clinic templates
 * @param options           List of available clinic immunization set templates
 * @since 2026-12-31
 */
public record CarlosImmunizationScheduleConfigViewModel(
        String demoNo,
        String patientLastName,
        String patientFirstName,
        String patientSex,
        String patientAge,
        String cancelUrl,
        String createTemplateUrl,
        List<ConfigOption> options) {

    public CarlosImmunizationScheduleConfigViewModel {
        options = List.copyOf(options);
    }

    /**
     * One selectable clinic immunization set template.
     *
     * @param id   String template ID sent in {@code chkSet}
     * @param name String template display name
     */
    public record ConfigOption(String id, String name) {
    }
}
