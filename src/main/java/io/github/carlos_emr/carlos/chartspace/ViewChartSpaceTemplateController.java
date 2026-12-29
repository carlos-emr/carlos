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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Optional;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * Gate action for the ChartSpace template editor ({@code encounter/chartspace/template}, #4349): the
 * ChartSpace page drawn for a made-up patient ({@link ChartSpaceSamplePatient}), where a provider
 * edits their layout without opening anyone's health record.
 *
 * <p>Check order is the contract: HTTP method (GET or HEAD, else 405), a logged-in session (else
 * {@link SecurityException}), {@code _pref w} (editing one's own layout; else
 * {@link SecurityException}), then the parameters (400). The page reads no patient: it takes no
 * patient id, and its boxes are filled in the browser with invented rows
 * ({@code chartspace-samples.js}). Its layout is the provider's own, which the layout endpoint saves
 * with its own checks.</p>
 *
 * <p>Parameters: {@code sample} is {@code none}, {@code some} (the default) or {@code lots};
 * {@code from} is {@code preferences} (the default) or {@code echart}, where the editor was opened
 * from.</p>
 *
 * @since 2026-12-09
 */
@PageController
public class ViewChartSpaceTemplateController extends PageSupport {

    /** Where the editor was opened from. */
    static final String FROM_PREFERENCES = "preferences";
    static final String FROM_ECHART = "echart";

    private final transient ChartSpaceLayoutService layoutService;
    private final transient ChartSpaceViewModelAssembler pages;

    public ViewChartSpaceTemplateController(ChartSpaceLayoutService layoutService,
                                        ChartSpaceViewModelAssembler pages) {
        this.layoutService = layoutService;
        this.pages = pages;
    }

    @GetMapping("/encounter/chartspace/template")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/chartspace/chartSpace.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedIn = LoggedInInfo.getLoggedInInfoFromSession(request);
        String sampleParam = request.getParameter("sample");
        Optional<ChartSpaceSamplePatient.Sample> sample = sampleParam == null
                ? Optional.of(ChartSpaceSamplePatient.Sample.SOME) : ChartSpaceSamplePatient.Sample.fromId(sampleParam);
        String from = request.getParameter("from") == null ? FROM_PREFERENCES : request.getParameter("from");
        if (sample.isEmpty() || !(FROM_PREFERENCES.equals(from) || FROM_ECHART.equals(from))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        var resolved = layoutService.resolve(loggedIn.getLoggedInProviderNo());
        request.setAttribute(ChartSpaceViewModel.ATTRIBUTE,
                pages.template(request, loggedIn, resolved, sample.get(), from));
        return SUCCESS;
    }
}
