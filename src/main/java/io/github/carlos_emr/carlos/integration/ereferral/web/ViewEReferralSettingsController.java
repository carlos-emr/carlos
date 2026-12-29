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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /admin/ereferral/viewSettings}: read-only Ontario eReferral/eConsult settings and
 * dead-letter queue visibility page ({@code _admin.ereferral r}).
 *
 * @since 2026-12-21
 */
@PageController
public class ViewEReferralSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralConfigDao configDao;
    private final transient EReferralMessageLogDao messageLogDao;
    private final transient EReferralPartnerCredentialService credentialService;

    public ViewEReferralSettingsController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralConfigDao.class),
                SpringUtils.getBean(EReferralMessageLogDao.class),
                SpringUtils.getBean(EReferralPartnerCredentialService.class));
    }

    public ViewEReferralSettingsController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralMessageLogDao messageLogDao,
            EReferralPartnerCredentialService credentialService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.credentialService = Objects.requireNonNull(credentialService, "credentialService");
    }

    @RequestMapping(path = "/admin/ereferral/viewSettings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/integration/ereferral/adminSettings.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL_ADMIN, "r", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.EREFERRAL_ADMIN + ")");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        EReferralConfig config = configDao.findSingleton().orElseGet(EReferralConfig::new);
        boolean canWrite = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL_ADMIN, "w", null);
        fillPage(request, config, messageLogDao.findDeadLettered(50), credentialService.isStored(), canWrite);
        // The buttons of this page put what they did in the address they lead back to.
        for (String outcome : List.of("saved", "requeued")) {
            if ("1".equals(request.getParameter(outcome))) {
                request.setAttribute("ereferralSettingsOutcome", "ereferral.admin.done." + outcome);
            }
        }
        return SUCCESS;
    }

    /** What the settings page needs, also when a refused save shows it again. */
    static void fillPage(
            HttpServletRequest request,
            EReferralConfig config,
            List<EReferralMessageLog> deadLetters,
            boolean credentialStored,
            boolean canWrite) {
        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralConfig", config);
        request.setAttribute("ereferralCredentialStored", credentialStored);
        request.setAttribute("deadLetterMessages", deadLetters);
        request.setAttribute("canWriteSettings", canWrite);
    }
}
