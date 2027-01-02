<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    CARLOS EMR — Flu Billing Report (fragment)

    Purpose:
        Influenza recall worklist. Lists every patient aged 65 or over who is
        eligible for an Ontario G590A/G591A influenza claim, alongside the date
        of their latest such claim in the selected year. A blank Billing Date
        marks a patient who still needs a flu shot.

    Data (from OntarioReportController):
        page (FluBillingReportViewModel): selected year, year options, provider
        filter options, and patient recall rows.

    @since 2026-08-06
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/report/fluBilling.js" defer="defer"/>

<div data-start="report.fluBilling">
    <div class="pb-2 mt-4 mb-3 border-bottom">
        <h4>
            <fmt:message key="oscarReport.oscarReportFluBilling.title"/>
            ${carlos:forHtmlContent(page.selectedYear)}
        </h4>
    </div>

    <form action="${pageContext.request.contextPath}/oscarReport/FluBilling" method="get"
          class="card card-body bg-body-tertiary d-flex flex-wrap align-items-center gap-2" id="fluForm">
        <select name="numMonth" class="form-select form-select-sm d-inline-block w-auto">
            <c:forEach var="yearOption" items="${page.yearOptions}">
                <option value="${carlos:forHtmlAttribute(yearOption.yearValue)}"
                        <c:if test="${yearOption.selected}">selected</c:if>>${carlos:forHtmlContent(yearOption.yearValue)}</option>
            </c:forEach>
        </select>
        <select name="proNo" class="form-select">
            <option value="-1" <c:if test="${page.allProvidersSelected}">selected</c:if>>
                <fmt:message key="oscarReport.oscarReportFluBilling.msgAllProviders"/>
            </option>
            <c:forEach var="provider" items="${page.providers}">
                <option value="${carlos:forHtmlAttribute(provider.providerNo)}"
                        <c:if test="${provider.selected}">selected</c:if>>${carlos:forHtmlContent(provider.formattedName)}</option>
            </c:forEach>
        </select>
        <button type="submit" class="btn btn-primary">
            <fmt:message key="oscarReport.oscarReportFluBilling.btnUpdate"/>
        </button>
    </form>

    <table class="table table-bordered table-striped table-sm table-hover">
        <thead>
        <tr>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgName"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgDOB"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgAge"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgRoster"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgPatientStatus"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgPhone"/></th>
            <th><fmt:message key="oscarReport.oscarReportFluBilling.msgBillingDate"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="row" items="${page.rows}">
            <tr>
                <td>${carlos:forHtmlContent(row.demoName)}</td>
                <td>${carlos:forHtmlContent(row.demoDob)}</td>
                <td>${carlos:forHtmlContent(row.demoAge)}</td>
                <td>${carlos:forHtmlContent(row.rosterStatus)}</td>
                <td>${carlos:forHtmlContent(row.patientStatus)}</td>
                <td>${carlos:forHtmlContent(row.demoPhone)}</td>
                <td>${carlos:forHtmlContent(row.billingDate)}</td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
