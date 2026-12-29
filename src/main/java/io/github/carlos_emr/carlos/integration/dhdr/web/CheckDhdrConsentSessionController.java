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
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentStepViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentSessionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentStepValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/consentSession}: says whether a consent session is still the user's current
 * one (plan section 6.2). It reads one row, writes nothing and sends nothing to the province.
 *
 * <p>A page with a consent step open asks every 15 seconds with {@code autoRefresh=true}, the
 * marker CARLOS's idle timers use for a page's own polling, so the poll never keeps an idle
 * session alive. The same request without the marker is the viewlet window's Stay signed in
 * button, which both timers count (section 6.4). It is POST only, like the other consent
 * routes, so both share one form of request and its CSRF token.</p>
 *
 * <p>Parameter: {@code overrideRef}. The decision must be this user's and this patient's;
 * otherwise the answer is 404. Requires {@code _rx} read for the patient the request names.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class CheckDhdrConsentSessionController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(CheckDhdrConsentSessionController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrConsentStepValidator> validator;
    private final ObjectProvider<DhdrConsentOverrideService> consentService;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrConsentStepViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param validator            DhdrConsentStepValidator reads the posted values
     * @param consentService       DhdrConsentOverrideService reads the session
     * @param searchService        DhdrSearchService gives today's date at the clinic
     * @param assembler            DhdrConsentStepViewModelAssembler builds the reply
     */
    public CheckDhdrConsentSessionController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrConsentStepValidator> validator,
            ObjectProvider<DhdrConsentOverrideService> consentService,
            ObjectProvider<DhdrSearchService> searchService,
            ObjectProvider<DhdrConsentStepViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.consentService = consentService;
        this.searchService = searchService;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/dhdr/consentSession", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availabilityResolver.getObject().resolve().isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        try {
            Optional<DhdrConsentSessionCommand> posted = validator.getObject().session(demographicNo,
                    request.getParameter("overrideRef"));
            if (posted.isEmpty()) {
                DhdrConsentReplies.writeInvalid(response, bundle, List.of());
                return NONE;
            }
            DhdrConsentStep step = consentService.getObject().checkSession(loggedInInfo.getLoggedInProviderNo(), posted.get());
            DhdrConsentReplies.writeStep(response, assembler.getObject(), step, demographicNo, bundle, searchService.getObject().today());
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            DhdrConsentReplies.writeInternalError(response, bundle, LOGGER, "consent session check", unexpected);
        }
        return NONE;
    }
}
