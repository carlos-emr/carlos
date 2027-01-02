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
package io.github.carlos_emr.carlos.dxresearch.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Read-only view gate for dxresearch form JSPs that previously rendered via
 * direct GET to a public {@code /oscarResearch/oscarDxResearch/*.jsp} URL.
 * Enforces {@code _dxresearch r} before the container forwards to the JSP.
 *
 * Used by:
 *  - {@code dxResearchCustomization.jsp} (admin popup to customize quick lists)
 *  - {@code dxResearchNewQuickList.jsp} (popup to create a new quick list)
 *  - {@code currentCodeList.jsp} (AJAX fragment for currently-selected codes)
 *  - {@code quickCodeList.jsp} (quick list code selection fragment)
 */
@Controller
@RequiresPrivilege("_dxresearch")
public final class ViewDxResearchController {

    private final SecurityInfoManager securityInfoManager;
    private final QuickCodeListViewModelAssembler quickCodeLists;
    private final CurrentCodeListViewModelAssembler currentCodeLists;

    /**
     * Creates the dxresearch read-only view gate controller.
     *
     * @param securityInfoManager SecurityInfoManager used to enforce patient-level {@code _dxresearch r} access
     * @param quickCodeLists      QuickCodeListViewModelAssembler used to populate {@code quickCodeList.jsp}
     * @param currentCodeLists    CurrentCodeListViewModelAssembler used to populate {@code currentCodeList.jsp}
     */
    public ViewDxResearchController(SecurityInfoManager securityInfoManager,
                                    QuickCodeListViewModelAssembler quickCodeLists,
                                    CurrentCodeListViewModelAssembler currentCodeLists) {
        this.securityInfoManager = securityInfoManager;
        this.quickCodeLists = quickCodeLists;
        this.currentCodeLists = currentCodeLists;
    }

    /**
     * Renders the dxresearch quick-list customization view.
     *
     * @param request HttpServletRequest current servlet request
     * @return String logical view name for {@code dxResearchCustomization.jsp}
     */
    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewDxResearchCustomization")
    public String viewDxResearchCustomization(HttpServletRequest request) {
        return showView(request, "oscarResearch/oscarDxResearch/dxResearchCustomization");
    }

    /**
     * Renders the new dxresearch quick-list form view.
     *
     * @param request HttpServletRequest current servlet request
     * @return String logical view name for {@code dxResearchNewQuickList.jsp}
     */
    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewDxResearchNewQuickList")
    public String viewDxResearchNewQuickList(HttpServletRequest request) {
        return showView(request, "oscarResearch/oscarDxResearch/dxResearchNewQuickList");
    }

    /**
     * Renders the current code list fragment, or an empty HTTP 200 response when {@code demographicNo} is blank.
     *
     * @param request HttpServletRequest current servlet request
     * @param response HttpServletResponse current servlet response, declared so a {@code null} return marks the response handled
     * @param model Model Spring MVC model populated with {@code page} for {@code currentCodeList.jsp}
     * @return String logical view name for {@code currentCodeList.jsp}, or {@code null} when {@code demographicNo} is missing or blank
     */
    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewCurrentCodeList")
    public String viewCurrentCodeList(HttpServletRequest request, HttpServletResponse response, Model model) {
        String view = showCodeList(request, "oscarResearch/oscarDxResearch/currentCodeList");
        if (view != null) {
            model.addAttribute("page", currentCodeLists.assemble(
                    request.getParameter("demographicNo"), request.getParameter("maxlen")));
        }
        return view;
    }

    /**
     * Renders the quick code list fragment, or an empty HTTP 200 response when {@code demographicNo} is blank.
     *
     * @param request HttpServletRequest current servlet request
     * @param response HttpServletResponse current servlet response, declared so a {@code null} return marks the response handled
     * @param model Model Spring MVC model populated with {@code page} for {@code quickCodeList.jsp}
     * @return String logical view name for {@code quickCodeList.jsp}, or {@code null} when {@code demographicNo} is missing or blank
     */
    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewQuickCodeList")
    public String viewQuickCodeList(HttpServletRequest request, HttpServletResponse response, Model model) {
        String view = showCodeList(request, "oscarResearch/oscarDxResearch/quickCodeList");
        if (view != null) {
            model.addAttribute("page", quickCodeLists.assemble(request.getParameter("demographicNo")));
        }
        return view;
    }

    private String showCodeList(HttpServletRequest request, String view) {
        String patient = request.getParameter("demographicNo");
        if (patient == null || patient.isBlank()) {
            // An empty billing selection has no code list to render.
            return null;
        }
        return showView(request, view);
    }

    private String showView(HttpServletRequest request, String view) {
        // Customization and quick-list setup are patient-free. Code lists use demographicNo.
        String patient = request.getParameter("demographicNo");
        if (patient != null) {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_dxresearch", "r");
        }
        return view;
    }
}
