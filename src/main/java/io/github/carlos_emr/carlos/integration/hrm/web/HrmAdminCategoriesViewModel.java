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
 * What {@code adminHrmCategories.jsp} shows.
 *
 * @param canWrite      whether the user may change the categories and the mappings
 * @param outcome       what the user has just done, or {@code null}
 * @param errors        why a category or a mapping was not saved
 * @param categories    the categories
 * @param subClassRules the mappings of reports to these categories
 * @since 2026-12-20
 */
public record HrmAdminCategoriesViewModel(
        boolean canWrite,
        Outcome outcome,
        List<String> errors,
        List<CategoryRow> categories,
        List<SubClassRuleRow> subClassRules) {

    /** What the administrator can have done before the page is shown again. */
    public enum Outcome {
        CATEGORY_SAVED,
        MAPPING_SAVED,
        MAPPING_DELETED,
        MAPPING_NOT_FOUND
    }

    /** The report classes of OntarioMD's HRM 1.1.2 and 4.3, one of which a new mapping names. */
    public List<String> standardClasses() {
        return List.of("Medical Records Report", "Diagnostic Imaging Report", "Cardio Respiratory Report");
    }

    public record CategoryRow(
            int id,
            String categoryName,
            String subClassNameMnemonic,
            String sendingFacilityId) {
    }

    /** @param categoryName empty if the mapping has no category */
    public record SubClassRuleRow(
            int id,
            String sendingFacilityId,
            String className,
            String subClassName,
            String subClassMnemonic,
            String subClassDescription,
            String categoryName) {
    }
}
