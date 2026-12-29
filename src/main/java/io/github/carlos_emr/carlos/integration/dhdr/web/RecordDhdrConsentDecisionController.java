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
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentDecisionValidator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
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
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/consentDecision}: records the user's answer to the consent prompt (DHDR09.04)
 * and, for Continue, starts the consent step (plan section 6).
 *
 * <p>Parameters: {@code searchRef}, the blocked search the prompt answers; {@code decision},
 * {@code CONTINUE}, {@code REFUSE} or {@code CANCEL}; and {@code reason}, optional, at most 512
 * characters. The decision is recorded before anything else happens. The search must be this
 * user's, for this patient, and must have recorded a consent block; otherwise the answer is 404.</p>
 *
 * <p>Requires {@code _rx} read for the patient the request names. The reply is JSON
 * ({@code DhdrConsentStepViewModel}) with the step's HTTP status.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class RecordDhdrConsentDecisionController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(RecordDhdrConsentDecisionController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrConsentDecisionValidator> validator;
    private final ObjectProvider<DhdrConsentOverrideService> consentService;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrConsentStepViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param validator            DhdrConsentDecisionValidator reads the posted decision
     * @param consentService       DhdrConsentOverrideService records it and starts the step
     * @param searchService        DhdrSearchService gives today's date at the clinic
     * @param assembler            DhdrConsentStepViewModelAssembler builds the reply
     */
    public RecordDhdrConsentDecisionController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrConsentDecisionValidator> validator,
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

    @RequestMapping(path = "/dhdr/consentDecision", method = {RequestMethod.GET, RequestMethod.POST})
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
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, locale);
        try {
            DhdrConsentDecisionValidator.Result posted = validator.getObject().parse(demographicNo,
                    request.getParameter("searchRef"), request.getParameter("decision"),
                    request.getParameter("reason"));
            if (!posted.isValid()) {
                DhdrConsentReplies.writeInvalid(response, bundle, posted.errors());
                return NONE;
            }
            DhdrConsentStep step = consentService.getObject().decide(request, loggedInInfo.getLoggedInProviderNo(), locale,
                    availability, posted.command());
            // Codes only: the reason the user typed stays in the decision row.
            LogAction.addLog(loggedInInfo, LogConst.ADD, LogConst.CON_DHDR, String.valueOf(demographicNo),
                    String.valueOf(demographicNo), "consent decision " + posted.command().decision().name() + " "
                            + step.status().name());
            DhdrConsentReplies.writeStep(response, assembler.getObject(), step, demographicNo, bundle, searchService.getObject().today());
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            DhdrConsentReplies.writeInternalError(response, bundle, LOGGER, "consent decision", unexpected);
        }
        return NONE;
    }
}
