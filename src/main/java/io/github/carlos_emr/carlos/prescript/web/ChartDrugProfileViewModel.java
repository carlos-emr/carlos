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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

/**
 * Immutable view model for {@code WEB-INF/jsp/rx/chartDrugProfile.jsp} and
 * {@code WEB-INF/jsp/carlosrx/chartDrugProfile.jsp}.
 *
 * @param labType String lab type overlay parameter
 * @param demographicNo String patient demographic identifier
 * @param testName String measurement test name overlay parameter
 * @param identifier String measurement identifier overlay parameter (defaults to {@code NULL})
 * @param timelineView MedicationTimelineView view consumed by the shared timeline fragments
 * @since 2027-01-01
 */
public record ChartDrugProfileViewModel(
        String labType,
        String demographicNo,
        String testName,
        String identifier,
        MedicationTimelineView timelineView) {
}
