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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET olis/resume}: handles {@code OneIdReturnDestination.OLIS_RESUME} ({@code /olis/resume})
 * after ONE ID step-up or reconnect, rendering {@code /WEB-INF/jsp/olis/resume.jsp}.
 *
 * @since 2026-12-20
 */
@PageController
public class ResumeOlisSearchController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_RESUME_MAX_AGE_MINUTES = 15;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;

    /**
     * Constructs the OLIS ONE ID resume action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     */
    public ResumeOlisSearchController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
    }

    /**
     * Enforces {@code _lab r}, GET method, Ontario + enabled status, and renders the resume page.
     *
     * @return String Struts result
     * @throws IOException if writing an HTTP error fails
     */
    @RequestMapping(path = "/olis/resume", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/olis/resume.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", null);
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisConfig config = configDao.getObject().findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        OlisWebReplies.applySensitiveHeaders(response);
        OlisWebReplies.applyPagePolicy(request, response, List.of());

        request.setAttribute("olisLocale", locale);
        request.setAttribute("olisSearchPath", request.getContextPath() + "/olis/search");
        request.setAttribute("olisMaxAgeMinutes", DEFAULT_RESUME_MAX_AGE_MINUTES);
        return SUCCESS;
    }
}
