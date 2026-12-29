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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 read-only action serving {@code GET admin/ViewHrmConfig}.
 *
 * <p>Enforces Ontario deployment availability and {@code _hrm.administrator} / {@code _admin.hrm}
 * read privilege, then assembles a strictly non-secret {@link HrmAdminConfigViewModel}
 * containing vault key-presence flags, recent poll runs, and open operational alerts.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class ViewHrmConfigController extends PageSupport {

    private static final long serialVersionUID = 1L;

    /** Request attribute name holding the immutable {@link HrmAdminConfigViewModel}. */
    public static final String VIEW_MODEL_ATTR = "hrmAdminConfig";

    private static final Set<String> ALLOWED_OUTCOMES = Set.of(
            "SAVED", "POLL_COMPLETED", "ALERT_ACKED", "ALERT_NOT_FOUND", "INVALID_ALERT");

    private static final Set<String> ALLOWED_POLL_STATUSES = Set.of(
            "SUCCESS", "PARTIAL", "FAILED", "SKIPPED_LOCKED", "DISABLED", "RUNNING");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final ObjectProvider<HrmAdminConfigViewModelAssembler> viewModelAssembler;

    public ViewHrmConfigController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            ObjectProvider<HrmAdminConfigViewModelAssembler> viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.viewModelAssembler = viewModelAssembler;
    }

    @RequestMapping(path = "/admin/ViewHrmConfig", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp")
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
        String outcomeCode = allowlisted(request.getParameter("outcome"), ALLOWED_OUTCOMES);
        String pollStatusCode = allowlisted(request.getParameter("pollStatus"), ALLOWED_POLL_STATUSES);

        HrmAdminConfigViewModel model = viewModelAssembler.getObject().assemble(loggedInInfo, canWrite, outcomeCode, pollStatusCode, List.of(),
                HrmAdminSupport.parsePositiveLong(request.getParameter("alertsPage")));
        HrmAdminSupport.applyNoStoreHeaders(response);
        request.setAttribute(VIEW_MODEL_ATTR, model);
        return SUCCESS;
    }

    private static String allowlisted(String raw, Set<String> allowed) {
        String normalized = HrmAdminSupport.normalizeToken(raw);
        return allowed.contains(normalized) ? normalized : "";
    }
}
