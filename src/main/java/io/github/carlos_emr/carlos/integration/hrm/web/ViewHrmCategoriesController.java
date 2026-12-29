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
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
    private final HrmAdminCategoriesViewModelAssembler viewModelAssembler;

    public ViewHrmCategoriesController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmAdminCategoriesViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.viewModelAssembler = viewModelAssembler;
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
        request.setAttribute(VIEW_MODEL_ATTR, viewModelAssembler.assemble(canWrite, outcomeCode, List.of()));
        return SUCCESS;
    }
}
