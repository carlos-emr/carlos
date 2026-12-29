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

package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Setup action that renders the Manage Letters page for viewing and uploading
 * report letter templates. Separates form rendering from upload processing
 * handled by {@link ManagePatientLettersController}.
 *
 * @since 2026-04-04
 */
@PageController
public final class ViewManageLettersController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientLetterTokenLoader patientLetterTokenLoader;

    public ViewManageLettersController(SecurityInfoManager securityInfoManager,
            PatientLetterTokenLoader patientLetterTokenLoader) {
        this.securityInfoManager = securityInfoManager;
        this.patientLetterTokenLoader = patientLetterTokenLoader;
    }

    /**
     * Verifies the logged-in user has reporting administration write privileges
     * ({@code _admin} write or {@code _admin.reporting} write), populates the sorted
     * {@code letterTokens} request attribute, and forwards to the Manage Letters JSP.
     *
     * @return String {@link ActionSupport#SUCCESS} on successful authorization
     * @throws SecurityException if the user lacks reporting administration write privilege
     */
    @RequestMapping(path = "/report/ViewManageLetters", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/ManageLetters.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        PatientLetterTemplateAccess.requireManage(securityInfoManager, loggedInInfo);

        List<String> letterTokens = patientLetterTokenLoader
                .knownTokens()
                .stream()
                .sorted()
                .toList();
        request.setAttribute("letterTokens", letterTokens);

        return SUCCESS;
    }
}
