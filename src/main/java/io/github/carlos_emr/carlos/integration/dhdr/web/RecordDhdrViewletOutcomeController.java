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
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletOutcomeCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentStepValidator;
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
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/viewletOutcome}: records how a consent session ended, sends its
 * {@code Patient-close} (CM06.03) and, after any outcome the viewlet returned, searches again
 * (DHDR11.02; plan sections 6.2 and 6.3).
 *
 * <p>Parameters: {@code overrideRef}; {@code ending}, how the session ended ({@code MESSAGE},
 * {@code CLOSED_NO_MESSAGE}, {@code WINDOW_LEFT}, {@code CONTEXT_ABANDONED},
 * {@code ORGANISATION_SWITCH}, {@code SUPERSEDED} or {@code NOT_LOADED}); for a message, the
 * viewlet's return codes, repeated as {@code successCode}, {@code errorCode} and
 * {@code utilityCode}; and {@code dropped}, how many codes the page did not accept. Only codes
 * are posted, never the viewlet's own text. The page sends the {@code WINDOW_LEFT} report as a
 * {@code keepalive} request while it goes. The decision must be this user's and this patient's;
 * otherwise the answer is 404.</p>
 *
 * <p>Requires {@code _rx} read for the patient the request names. The reply is JSON
 * ({@code DhdrConsentStepViewModel}, with the search that followed) with the step's HTTP status.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class RecordDhdrViewletOutcomeController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(RecordDhdrViewletOutcomeController.class);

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
     * @param consentService       DhdrConsentOverrideService records the outcome
     * @param searchService        DhdrSearchService gives today's date at the clinic
     * @param assembler            DhdrConsentStepViewModelAssembler builds the reply
     */
    public RecordDhdrViewletOutcomeController(SecurityInfoManager securityInfoManager,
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

    @RequestMapping(path = "/dhdr/viewletOutcome", method = {RequestMethod.GET, RequestMethod.POST})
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
        ResourceBundle bundle = ResourceBundle.getBundle(DhdrText.BUNDLE, LocaleUtils.resolveBundleLocale(request));
        try {
            Optional<DhdrViewletOutcomeCommand> posted = validator.getObject().outcome(demographicNo,
                    request.getParameter("overrideRef"), request.getParameter("ending"),
                    request.getParameterValues("successCode"), request.getParameterValues("errorCode"),
                    request.getParameterValues("utilityCode"), request.getParameter("dropped"));
            if (posted.isEmpty()) {
                DhdrConsentReplies.writeInvalid(response, bundle, List.of());
                return NONE;
            }
            DhdrConsentStep step = consentService.getObject().recordOutcome(request, loggedInInfo.getLoggedInProviderNo(),
                    availability, posted.get());
            LogAction.addLog(loggedInInfo, LogConst.UPDATE, LogConst.CON_DHDR, String.valueOf(demographicNo),
                    String.valueOf(demographicNo), "consent outcome " + posted.get().ending().name() + " "
                            + step.status().name() + (step.finalOutcome() == null ? "" : " " + step.finalOutcome().name()));
            DhdrConsentReplies.writeStep(response, assembler.getObject(), step, demographicNo, bundle, searchService.getObject().today());
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            DhdrConsentReplies.writeInternalError(response, bundle, LOGGER, "viewlet outcome", unexpected);
        }
        return NONE;
    }
}
