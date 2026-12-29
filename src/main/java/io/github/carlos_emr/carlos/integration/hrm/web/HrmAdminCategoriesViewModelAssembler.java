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
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.CategoryRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.SubClassRuleRow;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * The model of the HRM categories page: the categories and the facility/report-type rules. Used by the
 * page itself and by the two saves that come back with errors.
 *
 * @since 2026-12-29
 */
@Service
class HrmAdminCategoriesViewModelAssembler {

    private final HRMCategoryDao hrmCategoryDao;
    private final HrmFacilitySubClassRuleRepository subClassRuleRepository;

    HrmAdminCategoriesViewModelAssembler(
            HRMCategoryDao hrmCategoryDao, HrmFacilitySubClassRuleRepository subClassRuleRepository) {
        this.hrmCategoryDao = hrmCategoryDao;
        this.subClassRuleRepository = subClassRuleRepository;
    }

    HrmAdminCategoriesViewModel assemble(boolean canWrite, String outcomeCode, List<String> errors) {
        List<CategoryRow> categoryRows = new ArrayList<>();
        if (hrmCategoryDao != null) {
            List<HRMCategory> cats = hrmCategoryDao.listAllOrdered();
            if (cats != null) {
                for (HRMCategory cat : cats) {
                    if (cat == null || cat.getId() == null) {
                        continue;
                    }
                    categoryRows.add(new CategoryRow(
                            cat.getId().intValue(),
                            HrmAdminSupport.trimToEmpty(cat.getCategoryName()),
                            HrmAdminSupport.trimToEmpty(cat.getSubClassNameMnemonic()),
                            HrmAdminSupport.trimToEmpty(cat.getSendingFacilityId())));
                }
            }
        }

        List<SubClassRuleRow> ruleRows = new ArrayList<>();
        if (subClassRuleRepository != null) {
            List<HrmFacilitySubClassRule> rules = subClassRuleRepository.findAllOrdered();
            if (rules != null) {
                for (HrmFacilitySubClassRule rule : rules) {
                    if (rule == null || rule.getId() == null) {
                        continue;
                    }
                    HRMCategory linked = rule.getHrmCategory();
                    ruleRows.add(new SubClassRuleRow(
                            rule.getId().intValue(),
                            HrmAdminSupport.trimToEmpty(rule.getSendingFacilityId()),
                            HrmAdminSupport.trimToEmpty(rule.getClassName()),
                            HrmAdminSupport.trimToEmpty(rule.getSubClassName()),
                            HrmAdminSupport.trimToEmpty(rule.getSubClassMnemonic()),
                            HrmAdminSupport.trimToEmpty(rule.getSubClassDescription()),
                            linked != null ? linked.getId() : null,
                            linked != null ? HrmAdminSupport.trimToEmpty(linked.getCategoryName()) : ""));
                }
            }
        }

        return new HrmAdminCategoriesViewModel(
                canWrite,
                outcomeCode,
                errors,
                categoryRows,
                ruleRows,
                HrmAdminCategoriesViewModel.ONTARIOMD_REPORT_CLASSES);
    }
}
