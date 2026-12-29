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
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentContextCommand;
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
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/consentContext}: sends the context of a Continue again, the user-triggered
 * retry CM05.01 requires, or continues it here after closing the user's other consent session
 * (decision D13; plan section 6.2).
 *
 * <p>Parameters: {@code overrideRef}, the decision; {@code takeOver}, {@code true} when the user
 * chose to close the other session; and, with it, {@code takeOverRef}, the other session's decision
 * as the page was shown it. Only that session is closed: when another is open by then, the user is
 * offered that one instead. The decision must be this user's and this patient's; otherwise the
 * answer is 404 and nothing is read, written or sent.</p>
 *
 * <p>Requires {@code _rx} read for the patient the request names. The reply is JSON
 * ({@code DhdrConsentStepViewModel}) with the step's HTTP status.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class SubmitDhdrConsentContextController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(SubmitDhdrConsentContextController.class);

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
     * @param consentService       DhdrConsentOverrideService runs the step
     * @param searchService        DhdrSearchService gives today's date at the clinic
     * @param assembler            DhdrConsentStepViewModelAssembler builds the reply
     */
    public SubmitDhdrConsentContextController(SecurityInfoManager securityInfoManager,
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

    @RequestMapping(path = "/dhdr/consentContext", method = {RequestMethod.GET, RequestMethod.POST})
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
            Optional<DhdrConsentContextCommand> posted = validator.getObject().context(demographicNo,
                    request.getParameter("overrideRef"), request.getParameter("takeOver"),
                    request.getParameter("takeOverRef"));
            if (posted.isEmpty()) {
                DhdrConsentReplies.writeInvalid(response, bundle, List.of());
                return NONE;
            }
            DhdrConsentStep step = consentService.getObject().continueContext(request, loggedInInfo.getLoggedInProviderNo(),
                    locale, availability, posted.get());
            LogAction.addLog(loggedInInfo, LogConst.UPDATE, LogConst.CON_DHDR, String.valueOf(demographicNo),
                    String.valueOf(demographicNo), "consent context " + (posted.get().takeOver() ? "takeover " : "")
                            + step.status().name());
            DhdrConsentReplies.writeStep(response, assembler.getObject(), step, demographicNo, bundle, searchService.getObject().today());
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            DhdrConsentReplies.writeInternalError(response, bundle, LOGGER, "consent context", unexpected);
        }
        return NONE;
    }
}
