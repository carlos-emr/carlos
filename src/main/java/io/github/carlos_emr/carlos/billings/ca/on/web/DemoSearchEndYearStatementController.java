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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.PatientEndYearStatementSummary;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Demographic-only search invoked when the demographic-search popup
 * returns control to {@code endYearStatement/demosearch?demographic_no=...}.
 * Resolves the unique patient and exposes a partial {@link PatientEndYearStatementSummary}
 * with their identity fields populated (no billing aggregation) so the JSP
 * can show the patient banner above an empty invoice table.
 *
 * <p>Split out of the legacy {@code PatientEndYearStatementController#handleDemoSearch}
 * so the {@code endYearStatement/demosearch} URL has a single responsibility.</p>
 *
 * @since 2026-04-27
 */
@PageController
public class DemoSearchEndYearStatementController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientEndYearStatementService statementService;

    public DemoSearchEndYearStatementController(SecurityInfoManager securityInfoManager,
                                             PatientEndYearStatementService statementService) {
        this.securityInfoManager = securityInfoManager;
        this.statementService = statementService;
    }

    @RequestMapping(path = "/billing/CA/ON/endYearStatement/demosearch",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/endYearStatement.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/billing/CA/ON/endYearStatement.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        PatientEndYearStatements.echoNames(request);

        Demographic demographic;
        try {
            demographic = statementService.findUniquePatient(
                    loggedInInfo, request.getParameter("demographic_no"),
                    getFirstNameParam(), getLastNameParam());
        } catch (PatientEndYearStatementService.Failure ex) {
            addActionError(getText(ex.reason().i18nKey()));
            PatientEndYearStatements.logFailure(ex, request.getParameter("demographic_no"));
            return "failure";
        }

        PatientEndYearStatementSummary summary = PatientEndYearStatementSummary.builder()
                .patientNo(demographic.getChartNo())
                .patientName(demographic.getFormattedName())
                .hin(demographic.getHin())
                .address(demographic.getAddress() + " "
                        + demographic.getCity() + " " + ISO36612.forAddress(demographic.getProvince()))
                .phone(demographic.getPhone() + " " + demographic.getPhone2())
                .build();
        request.setAttribute("summary", summary);
        return SUCCESS;
    }

    @FormField
    private String firstNameParam;
    @FormField
    private String lastNameParam;

    public String getFirstNameParam() { return firstNameParam; }
    public void setFirstNameParam(String firstNameParam) { this.firstNameParam = firstNameParam; }

    public String getLastNameParam() { return lastNameParam; }
    public void setLastNameParam(String lastNameParam) { this.lastNameParam = lastNameParam; }
}
