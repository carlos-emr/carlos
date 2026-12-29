/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Gate action for the read-only ChartSpace page ({@code encounter/chartspace}).
 *
 * <p>Protects the page with the {@code _eChart} read privilege checked against
 * the requested patient, after validating the {@code demographicNo} parameter.
 * Check order is the contract: HTTP method, logged-in session, parameter
 * validity (400), privilege, then request attribute and view result.</p>
 *
 * <p>After the checks pass it loads the patient through {@code DemographicManager} (a missing
 * patient is a 404) and exposes the full name and localized age for the page title and heading.</p>
 *
 * <p>GET/HEAD only: the page is a pure view and must never mutate state, so
 * every other method is rejected with 405 before any other work.</p>
 *
 * <p>Deliberately does not touch {@code EctSessionBean} or any other
 * per-session "current chart" state: ChartSpace reads the id from the request
 * only, so it can be open alongside an already-open eChart for a different
 * patient without disturbing it.</p>
 *
 * @since 2026-10-08
 */
@PageController
public class ViewChartSpaceController extends PageSupport {

    private static final com.fasterxml.jackson.databind.ObjectMapper HEADER_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private final transient ChartSpaceRequestValidator validator;
    private final transient DemographicManager demographicManager;
    private final transient ChartSpaceLayoutService layoutService;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceViewModelAssembler pages;
    private final transient BiFunction<HttpServletRequest, LoggedInInfo, String> chartContexts;

    @Autowired
    public ViewChartSpaceController(ChartSpaceRequestValidator validator, DemographicManager demographicManager,
                                 ChartSpaceLayoutService layouts, SecurityInfoManager security,
                                 ChartSpaceViewModelAssembler pages) {
        this(validator, demographicManager, layouts, security, pages, ViewChartSpaceController::issueChartContext);
    }

    ViewChartSpaceController(ChartSpaceRequestValidator validator, DemographicManager demographicManager,
                          ChartSpaceLayoutService layouts, SecurityInfoManager security,
                          ChartSpaceViewModelAssembler pages,
                          BiFunction<HttpServletRequest, LoggedInInfo, String> chartContexts) {
        this.validator = validator;
        this.demographicManager = demographicManager;
        this.layoutService = layouts;
        this.securityInfoManager = security;
        this.pages = pages;
        this.chartContexts = chartContexts;
    }

    @RequestMapping(path = "/encounter/chartspace", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/chartspace/chartSpace.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validate(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }

        // Only after the validator has passed: the lookup re-checks _demographic r per patient. With
        // its extensions, MRP and next appointment, for the header's details (as the legacy header).
        Demographic patient = demographicManager.getDemographicWithExt(validated.get().loggedInInfo(),
                validated.get().demographicNo());
        if (patient == null) {
            // Direct response: own the error and end Struts processing. No identifiers in the message.
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // This window's chart program, chosen and checked as the legacy chart chooses its own
        // (Index2.jsp): a program queue's programId, else the provider's default, which must be one of
        // their programs; or the window's signed chartContext, carried back from the legacy chart.
        // Every box and the note search send it, and the notes frame and the legacy link carry it, so
        // they read under this window's program, not whichever chart window chose a program last.
        String chartContext;
        try {
            chartContext = chartContexts.apply(request, validated.get().loggedInInfo());
        } catch (SecurityException unavailableProgram) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Unavailable chart program selection");
            return NONE;
        }
        LoggedInInfo loggedIn = validated.get().loggedInInfo();
        String provider = loggedIn.getLoggedInProviderNo();
        String requested = request.getParameter("headerItems");
        if (requested != null) {
            if (!securityInfoManager.hasPrivilege(loggedIn, "_pref", "w", null)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            var values = pages.headerItems(request, provider, patient, requested);
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/json;charset=UTF-8");
            HEADER_JSON.writeValue(response.getOutputStream(), values);
            return NONE;
        }
        var resolved = layoutService.resolve(provider);
        var keys = ChartSpaceIssuedWidgets.issue(request.getSession(), resolved.layout());
        request.setAttribute("csCarlosRx", RxPageResolver.enabled(loggedIn));
        request.setAttribute(ChartSpaceViewModel.ATTRIBUTE,
                pages.chart(request, validated.get(), patient, chartContext, resolved, keys));
        return SUCCESS;
    }

    /**
     * Issues (or, for a request that carries one, checks) this chart window's signed program context,
     * as the legacy chart does before it opens (Index2.jsp).
     *
     * @param request  the ChartSpace page request, its patient already validated
     * @param loggedIn the provider opening the chart
     * @return the window's chart context token
     * @throws SecurityException if the program asked for is not one of the provider's, or a carried
     *         context is not this login's or this patient's
     */
    static String issueChartContext(HttpServletRequest request, LoggedInInfo loggedIn) {
        String provider = loggedIn.getLoggedInProviderNo();
        // A chart opened from another provider's schedule keeps that provider's default program, as
        // the legacy chart's entry bean does; membership is still checked against the caller.
        String entryProvider = request.getParameter("providerNo");
        if (entryProvider == null || !entryProvider.matches("[a-zA-Z0-9]{1,6}")) {
            entryProvider = provider;
        }
        ChartProgramContext.initialize(request, new EctProgram(request.getSession()), provider, entryProvider);
        return ChartProgramContext.token(request);
    }
}
