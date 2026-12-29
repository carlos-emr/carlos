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
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchDefaultCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchDefaultPersister;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchDefaultSavedViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.ResourceBundle;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST dhdr/searchDefault}: saves the period on the DHDR page as the user's own default
 * (plan section 13). A range is kept as "from N days ago to M days ago", so it never goes stale.
 * Searching with another period never changes a default; only this route does.
 *
 * <p>Order: {@code _rx} read and {@code _pref} write, then the method, then availability, then
 * the period is read into a {@link DhdrSearchDefaultCommand}.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class SaveDhdrSearchDefaultController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrSearchValidator> validator;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrSearchDefaultPersister> persister;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param validator            DhdrSearchValidator reads the posted period
     * @param searchService        DhdrSearchService gives the clinic's date
     * @param persister            DhdrSearchDefaultPersister saves the default
     */
    public SaveDhdrSearchDefaultController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrSearchValidator> validator,
            ObjectProvider<DhdrSearchService> searchService,
            ObjectProvider<DhdrSearchDefaultPersister> persister) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.searchService = searchService;
        this.persister = persister;
    }

    @RequestMapping(path = "/dhdr/searchDefault", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availabilityResolver.getObject().resolve().isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        LocalDate today = searchService.getObject().today();
        DhdrSearchValidator.Result period = validator.getObject().parse(request.getParameter("mode"),
                request.getParameter("days"), request.getParameter("from"), request.getParameter("to"), today);
        if (!period.isValid()) {
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, new DhdrSearchDefaultSavedViewModel(
                    false, DhdrText.get(bundle, "dhdr.history.msg.INVALID_REQUEST"), period.errors()));
            return NONE;
        }
        persister.getObject().save(new DhdrSearchDefaultCommand(loggedInInfo.getLoggedInProviderNo(),
                DhdrSearchDefault.ofPeriod(period.period(), today)));
        DhdrWebReplies.writeJson(response, HttpServletResponse.SC_OK, new DhdrSearchDefaultSavedViewModel(
                true, DhdrText.get(bundle, "dhdr.history.msg.defaultSaved"), List.of()));
        return NONE;
    }
}
