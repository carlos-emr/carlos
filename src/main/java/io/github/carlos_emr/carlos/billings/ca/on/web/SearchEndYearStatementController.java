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

import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Resolves a unique demographic from the {@code firstNameParam} /
 * {@code lastNameParam} / {@code demographicNoParam} request inputs,
 * aggregates their PAT-billing invoices in the supplied date range, and
 * stashes the result on the request and session for the JSP / downstream
 * PDF print action to render.
 *
 * <p>Split out of the legacy {@code PatientEndYearStatementController#handleSearch}
 * so the {@code endYearStatement/search} URL has a single responsibility.</p>
 *
 * @since 2026-04-27
 */
@PageController
public class SearchEndYearStatementController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientEndYearStatementService statementService;

    public SearchEndYearStatementController(SecurityInfoManager securityInfoManager,
                                         PatientEndYearStatementService statementService) {
        this.securityInfoManager = securityInfoManager;
        this.statementService = statementService;
    }

    @RequestMapping(path = "/billing/CA/ON/endYearStatement/search", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/endYearStatement.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/billing/CA/ON/endYearStatement.jsp")
    public String execute(HttpServletRequest request, PageMessages messages) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        PatientEndYearStatements.echoNames(request);
        request.setAttribute("fromDateParam", getFromDateParam());
        request.setAttribute("toDateParam", getToDateParam());

        Date fromDate;
        Date toDate;
        try {
            fromDate = PatientEndYearStatements.parseIso(getFromDateParam(), "from date");
            toDate = PatientEndYearStatements.parseIso(getToDateParam(), "to date");
        } catch (PatientEndYearStatements.InvalidDateFilterException ex) {
            messages.addErrorText(ex.getMessage());
            return "failure";
        }

        Demographic demographic;
        try {
            demographic = statementService.findUniquePatient(
                    loggedInInfo, getDemographicNoParam(),
                    getFirstNameParam(), getLastNameParam());
        } catch (PatientEndYearStatementService.Failure ex) {
            return failWithI18n(messages, ex);
        }

        PatientEndYearStatementService.Result result;
        try {
            result = statementService.aggregateInvoices(demographic, fromDate, toDate);
        } catch (PatientEndYearStatementService.Failure ex) {
            return failWithI18n(messages, ex);
        }

        request.setAttribute("summary", result.summary());
        request.setAttribute("result", result.invoices());
        // The statement shown, which the page's Print PDF prints whatever its date fields say by
        // then: they can be changed in place without pressing Create Statement again.
        request.setAttribute("statementDemographicNo", String.valueOf(demographic.getDemographicNo()));
        request.setAttribute("statementFromDate", fromDate == null ? "" : getFromDateParam());
        request.setAttribute("statementToDate", toDate == null ? "" : getToDateParam());
        return SUCCESS;
    }

    private String failWithI18n(PageMessages messages, PatientEndYearStatementService.Failure failure) {
        messages.addError(failure.reason().i18nKey());
        PatientEndYearStatements.logFailure(failure, getDemographicNoParam());
        return "failure";
    }

    @FormField
    private String firstNameParam;
    @FormField
    private String lastNameParam;
    @FormField
    private String fromDateParam;
    @FormField
    private String toDateParam;
    @FormField
    private String demographicNoParam;

    public String getFirstNameParam() { return firstNameParam; }
    public void setFirstNameParam(String firstNameParam) { this.firstNameParam = firstNameParam; }

    public String getLastNameParam() { return lastNameParam; }
    public void setLastNameParam(String lastNameParam) { this.lastNameParam = lastNameParam; }

    public String getFromDateParam() { return fromDateParam; }
    public void setFromDateParam(String fromDateParam) { this.fromDateParam = fromDateParam; }

    public String getToDateParam() { return toDateParam; }
    public void setToDateParam(String toDateParam) { this.toDateParam = toDateParam; }

    public String getDemographicNoParam() { return demographicNoParam; }
    public void setDemographicNoParam(String demographicNoParam) { this.demographicNoParam = demographicNoParam; }
}
