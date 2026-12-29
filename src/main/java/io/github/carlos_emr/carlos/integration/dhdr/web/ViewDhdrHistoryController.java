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
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrHistoryViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET dhdr/history}: the DHDR page for one patient (plan sections 5.2 and 11.3). The page
 * opens with the patient's CARLOS identity and the default search period; the user clicks Search to
 * post {@code dhdr/search} (the script auto-posts only when resuming a pending search straight
 * after a ONE ID reconnect). Enabled but not set up, the page still opens and says what an
 * administrator must finish.
 *
 * <p>Order: {@code _rx} read for the named patient, then the method, then availability (404
 * outside Ontario, while DHDR is disabled, and while its tables cannot be read).</p>
 *
 * @since 2026-12-08
 */
@PageController
public class ViewDhdrHistoryController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrHistoryViewModelAssembler> assembler;
    private final ObjectProvider<DhdrSearchService> searchService;
    private final ObjectProvider<DhdrFramePolicyResolver> framePolicyResolver;

    /**
     * @param securityInfoManager  SecurityInfoManager checks the privileges
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param assembler            DhdrHistoryViewModelAssembler builds the page
     * @param searchService        DhdrSearchService gives the clinic's date
     * @param framePolicyResolver  DhdrFramePolicyResolver gives the origins the consent viewlet may be framed from
     */
    public ViewDhdrHistoryController(SecurityInfoManager securityInfoManager,
            ObjectProvider<DhdrAvailabilityResolver> availabilityResolver,
            ObjectProvider<DhdrHistoryViewModelAssembler> assembler,
            ObjectProvider<DhdrSearchService> searchService,
            ObjectProvider<DhdrFramePolicyResolver> framePolicyResolver) {
        this.securityInfoManager = securityInfoManager;
        this.availabilityResolver = availabilityResolver;
        this.assembler = assembler;
        this.searchService = searchService;
        this.framePolicyResolver = framePolicyResolver;
    }

    @RequestMapping(path = "/dhdr/history", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/dhdr/history.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        DhdrAvailability availability = availabilityResolver.getObject().resolve();
        if (!availability.isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        boolean canSaveDefault = securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null);
        Optional<DhdrHistoryViewModel> model = assembler.getObject().assemble(demographicNo,
                loggedInInfo.getLoggedInProviderNo(), availability, canSaveDefault,
                LocaleUtils.resolveBundleLocale(request), searchService.getObject().today());
        if (model.isEmpty()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_DHDR, String.valueOf(demographicNo),
                String.valueOf(demographicNo), "history");

        DhdrWebReplies.applySensitiveHeaders(response);
        // The consent viewlet is framed from an allowlisted origin, and may sign in to ONE ID in
        // its frame; any other frame is refused by the browser and reported to the page.
        DhdrWebReplies.applyPagePolicy(request, response, framePolicyResolver.getObject().frameOrigins());
        request.setAttribute("model", model.get());
        return SUCCESS;
    }
}
