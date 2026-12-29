/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import java.util.List;

/**
 * Immutable ViewModel rendered by
 * {@code /WEB-INF/jsp/hospitalReportManager/adminHrmCategories.jsp} for HRM category
 * administration and facility/report-type subclass preference mapping.
 *
 * @param canWrite        boolean whether the caller holds HRM admin write privilege
 * @param outcomeCode     String allowlisted PRG outcome token (or {@code ""})
 * @param errors          List of safe validation error messages
 * @param categories      List of configured HRM categories
 * @param subClassRules   List of configured facility/wildcard subclass classification rules
 * @param standardClasses List of OntarioMD HRM v4.3 standard report class names
 * @since 2026-12-20
 */
public record HrmAdminCategoriesViewModel(
        boolean canWrite,
        String outcomeCode,
        List<String> errors,
        List<CategoryRow> categories,
        List<SubClassRuleRow> subClassRules,
        List<String> standardClasses) {

    /** OntarioMD HRM 1.1.2 / v4.3 clinical report classes. */
    public static final List<String> ONTARIOMD_REPORT_CLASSES = List.of(
            "Medical Records Report",
            "Diagnostic Imaging Report",
            "Cardio Respiratory Report");

    public HrmAdminCategoriesViewModel {
        outcomeCode = outcomeCode == null ? "" : outcomeCode;
        errors = errors == null ? List.of() : List.copyOf(errors);
        categories = categories == null ? List.of() : List.copyOf(categories);
        subClassRules = subClassRules == null ? List.of() : List.copyOf(subClassRules);
        standardClasses = standardClasses == null || standardClasses.isEmpty()
                ? ONTARIOMD_REPORT_CLASSES
                : List.copyOf(standardClasses);
    }

    /**
     * Immutable view of one {@code HRMCategory} record.
     */
    public record CategoryRow(
            int id,
            String categoryName,
            String subClassNameMnemonic,
            String sendingFacilityId) {
    }

    /**
     * Immutable view of one {@code HRMSubClass} facility/wildcard mapping rule.
     */
    public record SubClassRuleRow(
            int id,
            String sendingFacilityId,
            String className,
            String subClassName,
            String subClassMnemonic,
            String subClassDescription,
            Integer categoryId,
            String categoryName) {
    }
}
