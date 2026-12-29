/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrGatewayTimeoutResolver;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.ResourceBundle;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET admin/dhdr/settings}: the DHDR settings page (plan sections 11.5 and 13).
 *
 * <p>Requires {@code _admin.dhdr.config} read; the form's save button is shown only with write.
 * The page exists on Ontario installs only (404 elsewhere), whether or not DHDR is switched on,
 * and while the DHDR tables cannot be read it shows a notice naming the migration to apply.</p>
 *
 * <p>Parameter: {@code outcome}, set by the save's redirect: {@code SAVED} or {@code UNCHANGED}.
 * Any other value is ignored, so the parameter cannot put other text on the page.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class ViewDhdrSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrGatewayTimeoutResolver> timeoutResolver;
    private final ObjectProvider<DhdrSettingsViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state and settings
     * @param timeoutResolver      DhdrGatewayTimeoutResolver reads the gateway timeout in force
     * @param assembler            DhdrSettingsViewModelAssembler builds the page's model
     */
    public ViewDhdrSettingsController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrGatewayTimeoutResolver> timeoutResolver,
            ObjectProvider<DhdrSettingsViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.timeoutResolver = timeoutResolver;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/admin/dhdr/settings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/dhdr/settings.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, DhdrPrivileges.ADMIN_CONFIG, "r", null)) {
            throw new SecurityException("missing required sec object (" + DhdrPrivileges.ADMIN_CONFIG + ")");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isOntario()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        boolean canWrite = securityInfoManager.hasPrivilege(loggedInInfo, DhdrPrivileges.ADMIN_CONFIG, "w", null);
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        DhdrWebReplies.applySensitiveHeaders(response);
        request.setAttribute("model", assembler.getObject().assemble(availability, canWrite, null, List.of(),
                redirectedOutcome(request.getParameter("outcome")), timeoutResolver.getObject().readTimeoutSeconds(), bundle));
        return SUCCESS;
    }

    private static DhdrSettingsViewModelAssembler.Outcome redirectedOutcome(String value) {
        if (DhdrSettingsViewModelAssembler.Outcome.SAVED.name().equals(value)) {
            return DhdrSettingsViewModelAssembler.Outcome.SAVED;
        }
        if (DhdrSettingsViewModelAssembler.Outcome.UNCHANGED.name().equals(value)) {
            return DhdrSettingsViewModelAssembler.Outcome.UNCHANGED;
        }
        return null;
    }
}
