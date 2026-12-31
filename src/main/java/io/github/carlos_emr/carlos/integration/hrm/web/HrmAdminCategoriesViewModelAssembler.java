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

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.CategoryRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.SubClassRuleRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * What the page with the HRM categories shows: the categories, and which reports of which hospital belong to them.
 *
 * @since 2026-12-29
 */
@Service
class HrmAdminCategoriesViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final HRMCategoryDao categories;
    private final HrmFacilitySubClassRuleRepository mappings;

    HrmAdminCategoriesViewModelAssembler(SecurityInfoManager securityInfoManager, HRMCategoryDao categories,
                                         HrmFacilitySubClassRuleRepository mappings) {
        this.securityInfoManager = securityInfoManager;
        this.categories = categories;
        this.mappings = mappings;
    }

    /** @param outcome what the user has just done, or {@code null} */
    HrmAdminCategoriesViewModel assemble(LoggedInInfo user, Outcome outcome, List<String> errors) {
        return new HrmAdminCategoriesViewModel(
                HrmAdminRight.has(securityInfoManager, user, SecurityInfoManager.WRITE),
                outcome,
                errors,
                categories.listAllOrdered().stream()
                        .map(category -> new CategoryRow(category.getId(), category.getCategoryName(),
                                category.getSubClassNameMnemonic(), category.getSendingFacilityId()))
                        .toList(),
                mappings.findAllOrdered().stream()
                        .map(mapping -> new SubClassRuleRow(mapping.getId(), mapping.getSendingFacilityId(),
                                mapping.getClassName(), mapping.getSubClassName(), mapping.getSubClassMnemonic(),
                                mapping.getSubClassDescription(),
                                mapping.getHrmCategory() == null ? "" : mapping.getHrmCategory().getCategoryName()))
                        .toList());
    }
}
