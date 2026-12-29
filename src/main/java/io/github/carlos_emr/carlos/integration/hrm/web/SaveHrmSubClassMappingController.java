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
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 POST-only action serving {@code POST admin/SaveHrmSubClassMapping} to persist
 * OntarioMD HRM facility/wildcard subclass classification rules in {@code HRMSubClass}.
 *
 * @since 2026-12-20
 */
@PageController
public class SaveHrmSubClassMappingController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int MAX_FIELD_LEN = 255;
    private static final int MAX_FACILITY_LEN = 50;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HRMCategoryDao hrmCategoryDao;
    private final transient HrmFacilitySubClassRuleRepository subClassRuleRepository;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily.
     */
    public SaveHrmSubClassMappingController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                HrmAdminSupport.optionalBean(HrmFeatureAvailability.class),
                SpringUtils.getBean(HRMCategoryDao.class),
                HrmAdminSupport.optionalBean(HrmFacilitySubClassRuleRepository.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     */
    public SaveHrmSubClassMappingController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HRMCategoryDao hrmCategoryDao,
            HrmFacilitySubClassRuleRepository subClassRuleRepository) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability != null ? featureAvailability : new HrmFeatureAvailability();
        this.hrmCategoryDao = hrmCategoryDao;
        this.subClassRuleRepository = subClassRuleRepository;
    }

    @RequestMapping(path = "/admin/SaveHrmSubClassMapping", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/hospitalReportManager/adminHrmCategories.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!HrmAdminSupport.requirePost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = HrmAdminSupport.requireAdminPrivilege(
                securityInfoManager, request, SecurityInfoManager.WRITE);
        if (!featureAvailability.isOntarioDeployment()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (subClassRuleRepository == null) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }

        List<String> errors = new ArrayList<>();
        String className = HrmAdminSupport.trimToNull(request.getParameter("className"));
        String subClassName = HrmAdminSupport.trimToNull(request.getParameter("subClassName"));
        String subClassMnemonic = HrmAdminSupport.trimToNull(request.getParameter("subClassMnemonic"));
        String subClassDescription = HrmAdminSupport.trimToNull(request.getParameter("subClassDescription"));
        String sendingFacilityId = HrmAdminSupport.trimToNull(request.getParameter("sendingFacilityId"));
        if (sendingFacilityId == null) {
            sendingFacilityId = "*";
        }
        Integer categoryId = HrmAdminSupport.parseInteger(request.getParameter("hrmCategoryId"));

        if (className == null) {
            errors.add("Report class is required");
        } else if (className.length() > MAX_FIELD_LEN) {
            errors.add("Report class exceeds maximum length of 255 characters");
        }
        if (subClassName == null) {
            errors.add("Subclass name is required");
        } else if (subClassName.length() > MAX_FIELD_LEN) {
            errors.add("Subclass name exceeds maximum length of 255 characters");
        }
        if (subClassMnemonic != null && subClassMnemonic.length() > MAX_FIELD_LEN) {
            errors.add("Subclass mnemonic exceeds maximum length of 255 characters");
        }
        if (subClassDescription != null && subClassDescription.length() > MAX_FIELD_LEN) {
            errors.add("Subclass description exceeds maximum length of 255 characters");
        }
        if (sendingFacilityId.length() > MAX_FACILITY_LEN) {
            errors.add("Sending facility ID exceeds maximum length of 50 characters");
        }

        HRMCategory category = null;
        if (categoryId == null || categoryId.intValue() <= 0) {
            errors.add("Target HRM category is required");
        } else {
            category = hrmCategoryDao.find(categoryId.intValue());
            if (category == null) {
                errors.add("Selected HRM category was not found");
            }
        }

        if (!errors.isEmpty()) {
            ViewHrmCategoriesController view = new ViewHrmCategoriesController(
                    securityInfoManager, featureAvailability, hrmCategoryDao, subClassRuleRepository);
            HrmAdminSupport.applyNoStoreHeaders(response);
            request.setAttribute(ViewHrmCategoriesController.VIEW_MODEL_ATTR,
                    view.assembleModel(true, "", errors));
            return INPUT;
        }

        HrmFacilitySubClassRule existing = subClassRuleRepository.findExact(
                className, subClassName, sendingFacilityId, subClassMnemonic);
        HrmFacilitySubClassRule rule = existing != null ? existing : new HrmFacilitySubClassRule();
        rule.setClassName(className);
        rule.setSubClassName(subClassName);
        rule.setSubClassMnemonic(subClassMnemonic);
        rule.setSubClassDescription(subClassDescription);
        rule.setSendingFacilityId(sendingFacilityId);
        rule.setHrmCategory(category);

        if (existing != null) {
            subClassRuleRepository.merge(rule);
        } else {
            subClassRuleRepository.persist(rule);
        }

        LogAction.addLogSynchronous(
                loggedInInfo,
                existing != null ? LogConst.UPDATE : LogConst.ADD,
                LogConst.CON_HRM,
                rule.getId() == null ? "" : String.valueOf(rule.getId()),
                null,
                "hrm.subclass.mapping.save");

        HrmAdminSupport.redirectSeeOther(request, response, "/admin/ViewHrmCategories?outcome=MAPPING_SAVED");
        return NONE;
    }
}
