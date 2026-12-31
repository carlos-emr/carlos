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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * The read-only ChartSpace page ({@code encounter/chartspace}) and the values that its layout editor adds to the
 * header of the page.
 *
 * <p>{@link ChartSpaceRequestValidator} checks the patient first: 400 for a request without a usable
 * {@code demographicNo}, {@code _eChart r} and {@code _demographic r} for the patient, the record and the program
 * domain. Only then is the patient loaded; one that does not exist is a 404.</p>
 *
 * <p>Deliberately does not touch {@code EctSessionBean} or any other
 * per-session "current chart" state: ChartSpace reads the id from the request
 * only, so it can be open alongside an already-open eChart for a different
 * patient without disturbing it.</p>
 *
 * @since 2026-10-08
 */
@Controller
public class ViewChartSpaceController {

    private final ChartSpaceRequestValidator validator;
    private final DemographicManager demographicManager;
    private final ChartSpaceLayoutService layoutService;
    private final ChartSpaceViewModelAssembler pages;

    public ViewChartSpaceController(ChartSpaceRequestValidator validator, DemographicManager demographicManager,
            ChartSpaceLayoutService layoutService, ChartSpaceViewModelAssembler pages) {
        this.validator = validator;
        this.demographicManager = demographicManager;
        this.layoutService = layoutService;
        this.pages = pages;
    }

    @GetMapping(path = "/encounter/chartspace", params = "!headerItems")
    @RequiresSignIn("checks _eChart and _demographic for the patient")
    public String show(@RequestParam(required = false) String demographicNo, LoggedInInfo user,
            HttpServletRequest request, Model model) throws IOException {
        ChartSpaceRequestValidator.Validated validated = validator.validate(user, demographicNo);
        Demographic patient = patient(validated);
        String chartContext = issueChartContext(request, user);
        ChartSpaceLayoutService.Resolved resolved = layoutService.resolve(user.getLoggedInProviderNo());
        var keys = ChartSpaceIssuedWidgets.issue(request.getSession(), resolved.layout());
        model.addAttribute("csCarlosRx", RxPageResolver.enabled(user));
        model.addAttribute(ChartSpaceViewModel.ATTRIBUTE,
                pages.chart(request, validated, patient, chartContext, resolved, keys));
        return "chartspace/chartSpace";
    }

    /** The values of the patient's details that a provider adds to the header while editing their layout, as JSON. */
    @GetMapping("/encounter/chartspaceHeaderItems")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void headerItems(@RequestParam(required = false) String demographicNo, @RequestParam String headerItems,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        Demographic patient = patient(validator.validate(user, demographicNo));
        // Refuses a request that carries the context of another login, patient or program, as the page does.
        issueChartContext(request, user);
        JsonResponseWriter.write(response,
                pages.headerItems(request, user.getLoggedInProviderNo(), patient, headerItems));
    }

    /** The patient with the extensions, the MRP and the next appointment, which the header of the page shows. */
    private Demographic patient(ChartSpaceRequestValidator.Validated validated) {
        Demographic patient = demographicManager.getDemographicWithExt(validated.loggedInInfo(), validated.demographicNo());
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return patient;
    }

    /**
     * Issues (or, for a request that carries one, checks) this chart window's signed program context,
     * as the legacy chart does before it opens (Index2.jsp): a program queue's programId, else the
     * provider's default, which must be one of their programs; or the window's own context, carried
     * back from the legacy chart. Every box and the note search send it, and the notes frame and the
     * legacy link carry it, so they read under this window's program, not whichever chart window
     * chose a program last.
     *
     * @param request  the ChartSpace page request, its patient already validated
     * @param loggedIn the provider opening the chart
     * @return the window's chart context token
     * @throws SecurityException if the program asked for is not one of the provider's, or a carried
     *         context is not this login's or this patient's
     */
    String issueChartContext(HttpServletRequest request, LoggedInInfo loggedIn) {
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
