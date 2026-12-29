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
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 POST-only action serving {@code POST admin/DeleteHrmSubClassMapping} to delete
 * an HRM facility/wildcard subclass classification rule.
 *
 * @since 2026-12-20
 */
@PageController
public class DeleteHrmSubClassMappingController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HrmFacilitySubClassRuleRepository subClassRuleRepository;

    /**
     * Public no-argument constructor resolving Spring-managed collaborators lazily.
     */
    public DeleteHrmSubClassMappingController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                HrmAdminSupport.optionalBean(HrmFeatureAvailability.class),
                HrmAdminSupport.optionalBean(HrmFacilitySubClassRuleRepository.class));
    }

    /**
     * Explicit constructor for dependency injection and unit testing.
     */
    public DeleteHrmSubClassMappingController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmFacilitySubClassRuleRepository subClassRuleRepository) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability != null ? featureAvailability : new HrmFeatureAvailability();
        this.subClassRuleRepository = subClassRuleRepository;
    }

    @RequestMapping(path = "/admin/DeleteHrmSubClassMapping", method = {RequestMethod.GET, RequestMethod.POST})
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

        Integer mappingId = HrmAdminSupport.parseInteger(request.getParameter("mappingId"));
        if (mappingId == null || mappingId.intValue() <= 0) {
            HrmAdminSupport.redirectSeeOther(request, response, "/admin/ViewHrmCategories?outcome=MAPPING_NOT_FOUND");
            return NONE;
        }

        boolean removed = subClassRuleRepository.remove(mappingId);
        if (removed) {
            LogAction.addLogSynchronous(
                    loggedInInfo,
                    LogConst.DELETE,
                    LogConst.CON_HRM,
                    String.valueOf(mappingId),
                    null,
                    "hrm.subclass.mapping.delete");
        }
        String outcome = removed ? "MAPPING_DELETED" : "MAPPING_NOT_FOUND";
        HrmAdminSupport.redirectSeeOther(request, response, "/admin/ViewHrmCategories?outcome=" + outcome);
        return NONE;
    }
}
