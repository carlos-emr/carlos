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
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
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
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * {@code POST dhdr/search}: one DHDR search for one patient, answered as JSON (plan section 5.2).
 * Every handled outcome, including "not set up" and "connect ONE ID", is answered 200 with the
 * classification in the body; a period that is not accepted is answered 400 and not logged; an
 * unexpected failure is answered 503.
 *
 * <p>Order: {@code _rx} read for the named patient, then the method, then availability, then the
 * period is read into a {@link DhdrSearchCommand}.</p>
 *
 * @since 2026-12-08
 */
@PageController
public class SearchDhdrController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(SearchDhdrController.class);

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrSearchValidator> validator;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrSearchResultViewModelAssembler> assembler;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param validator            DhdrSearchValidator reads the posted period
     * @param searchService        DhdrSearchService runs the search
     * @param assembler            DhdrSearchResultViewModelAssembler builds the reply
     */
    public SearchDhdrController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrSearchValidator> validator,
            ObjectProvider<DhdrSearchService> searchService,
            ObjectProvider<DhdrSearchResultViewModelAssembler> assembler) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.validator = validator;
        this.searchService = searchService;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/dhdr/search", method = {RequestMethod.GET, RequestMethod.POST})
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
        ZoneId zone = ZoneId.systemDefault();
        try {
            LocalDate today = searchService.getObject().today();
            DhdrSearchValidator.Result period = validator.getObject().parse(request.getParameter("mode"),
                    request.getParameter("days"), request.getParameter("from"), request.getParameter("to"), today);
            DhdrSearchResult result;
            if (period.isValid()) {
                result = searchService.getObject().search(request, loggedInInfo.getLoggedInProviderNo(), availability,
                        DhdrSearchCommand.retrieval(demographicNo, period.period()));
                LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DHDR, String.valueOf(demographicNo),
                        String.valueOf(demographicNo), "search " + result.outcome().name());
            } else {
                result = DhdrSearchResult.invalidRequest(period.errors(), Clock.systemUTC().instant());
            }
            DhdrSearchResultViewModel model = assembler.getObject().assemble(result, demographicNo, bundle, zone, today);
            int status = result.outcome() == DhdrSearchOutcome.INVALID_REQUEST
                    ? HttpServletResponse.SC_BAD_REQUEST : HttpServletResponse.SC_OK;
            DhdrWebReplies.writeJson(response, status, model);
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            // The exception's message can carry what the service returned; only its type is logged.
            LOGGER.error("DHDR search failed unexpectedly: {}", unexpected.getClass().getName());
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, Map.of(
                    "outcome", "INTERNAL_ERROR",
                    "message", DhdrText.get(bundle, "dhdr.history.msg.INTERNAL_ERROR")));
        }
        return NONE;
    }
}
