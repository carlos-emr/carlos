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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PagePath;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
 */
@PageController
@RequiresPrivilege("_dxresearch")
public final class ViewDxResearchController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    public ViewDxResearchController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewDxResearchCustomization")
    @Outcome(view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchCustomization.jsp")
    public String viewDxResearchCustomization(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewDxResearchNewQuickList")
    @Outcome(view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearchNewQuickList.jsp")
    public String viewDxResearchNewQuickList(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewCurrentCodeList")
    @Outcome(view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/currentCodeList.jsp")
    public String viewCurrentCodeList(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/oscarResearch/oscarDxResearch/ViewQuickCodeList")
    @Outcome(view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/quickCodeList.jsp")
    public String viewQuickCodeList(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Customization and quick-list setup are patient-free. Code lists use demographicNo.
        String patient = request.getParameter("demographicNo");
        if (PagePath.of(request).endsWith("CodeList") && (patient == null || patient.isBlank())) {
            // An empty billing selection has no code list to render.
            return NONE;
        }
        if (patient != null) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_dxresearch", "r");
        }
        return SUCCESS;
    }
}
