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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.CategoryRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.SubClassRuleRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 read-only action serving {@code GET admin/ViewHrmCategories} for HRM category
 * and OntarioMD facility/report-type subclass preference management.
 *
 * @since 2026-12-20
 */
@PageController
public class ViewHrmCategoriesController extends PageSupport {

    private static final long serialVersionUID = 1L;

    /** Request attribute name holding the immutable {@link HrmAdminCategoriesViewModel}. */
    public static final String VIEW_MODEL_ATTR = "hrmAdminCategories";

    private static final Set<String> ALLOWED_OUTCOMES = Set.of(
            "CATEGORY_SAVED", "MAPPING_SAVED", "MAPPING_DELETED", "MAPPING_NOT_FOUND");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HRMCategoryDao hrmCategoryDao;
    private final transient HrmFacilitySubClassRuleRepository subClassRuleRepository;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily.
     */
    public ViewHrmCategoriesController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                HrmAdminSupport.optionalBean(HrmFeatureAvailability.class),
                SpringUtils.getBean(HRMCategoryDao.class),
                HrmAdminSupport.optionalBean(HrmFacilitySubClassRuleRepository.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     */
    public ViewHrmCategoriesController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HRMCategoryDao hrmCategoryDao,
            HrmFacilitySubClassRuleRepository subClassRuleRepository) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability != null ? featureAvailability : new HrmFeatureAvailability();
        this.hrmCategoryDao = hrmCategoryDao;
        this.subClassRuleRepository = subClassRuleRepository;
    }

    @RequestMapping(path = "/admin/ViewHrmCategories", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/hospitalReportManager/adminHrmCategories.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!HrmAdminSupport.requireGet(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = HrmAdminSupport.requireAdminPrivilege(
                securityInfoManager, request, SecurityInfoManager.READ);
        if (!featureAvailability.isOntarioDeployment()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        boolean canWrite = HrmAdminSupport.hasAdminPrivilege(
                securityInfoManager, loggedInInfo, SecurityInfoManager.WRITE);
        String normalizedOutcome = HrmAdminSupport.normalizeToken(request.getParameter("outcome"));
        String outcomeCode = ALLOWED_OUTCOMES.contains(normalizedOutcome) ? normalizedOutcome : "";

        HrmAdminSupport.applyNoStoreHeaders(response);
        request.setAttribute(VIEW_MODEL_ATTR, assembleModel(canWrite, outcomeCode, List.of()));
        return SUCCESS;
    }

    HrmAdminCategoriesViewModel assembleModel(boolean canWrite, String outcomeCode, List<String> errors) {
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
