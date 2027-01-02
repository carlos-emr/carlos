<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Page role: shows the patients of a patient set, to mark them as not eligible or to take them out of the set.
  Attributes: setNames, the names of all sets; when a set is chosen also setName, members, and providerNames.
  Use CARLOS encoding helpers for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="dtLangCode"/>
<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnDisplaySet" var="displaySetLabel"/>
<fmt:message key="oscarReport.oscarReportDemoSetEdit.msgIneligible" var="ineligibleTitle"/>
<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnSetIneligible" var="setIneligibleLabel"/>
<fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDelete" var="deleteTitle"/>
<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnDelete" var="deleteLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemographic"/> - <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgSetEdit"/></title>

        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>

        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/patientSetEdit.js" defer="defer"/>
    </head>

    <body class="preview" id="top">

    <div class="container">

        <div class="pb-2 mt-4 mb-3 border-bottom">
            <h3><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemographic"/> - <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgSetEdit"/></h3>
        </div>

        <section id="mainContent" data-start="report.patientSetEdit"
                 data-dt-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(dtLangCode)}.json">
            <form class="card card-body bg-body-tertiary form-search" method="post" action="${pageContext.request.contextPath}/report/DemographicSetEdit">
                <div><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgPatientSet"/>: <select name="patientSet">
                    <option value="-1"><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgOptionSet"/></option>
                    <c:forEach var="name" items="${setNames}">
                        <option value="${carlos:forHtmlAttribute(name)}">${carlos:forHtmlContent(name)}</option>
                    </c:forEach>
                </select> <input type="submit" class="btn btn-secondary"
                                 value="${carlos:forHtmlAttribute(displaySetLabel)}"/>
                </div>
            </form>
            <c:if test="${members != null}">
                <form method="post" action="${pageContext.request.contextPath}/report/SetEligibility">
                    <input type="submit" class="btn btn-secondary" data-bs-toggle="tooltip"
                           title="${carlos:forHtmlAttribute(ineligibleTitle)}"
                           value="${carlos:forHtmlAttribute(setIneligibleLabel)}">
                    <input type="submit" class="btn btn-secondary"
                           formaction="${pageContext.request.contextPath}/report/DemographicSetRemovePatients"
                           title="${carlos:forHtmlAttribute(deleteTitle)}"
                           value="${carlos:forHtmlAttribute(deleteLabel)}">
                    <input type="hidden" name="setName" value="${carlos:forHtmlAttribute(setName)}">

                    <table id="demoTable" class="ele table table-striped table-sm">
                        <thead>
                        <tr>
                            <th>&nbsp;<input type="checkbox" id="select_all" data-on-change="report.patientSetEdit.selectAll"></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemo"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgName"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDOB"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgAge"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgRoster"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDoctor"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgEligibility"/></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="member" items="${members}">
                            <c:set var="patient" value="${member.patient}"/>
                            <tr>
                                <td><input type="checkbox" name="demoNo" class="form-check-input"
                                           value="${carlos:forHtmlAttribute(member.demographicNo)}"></td>
                                <td>${carlos:forHtmlContent(member.demographicNo)}</td>
                                <td>${carlos:forHtmlContent(patient.lastName)}, ${carlos:forHtmlContent(patient.firstName)}</td>
                                <td><c:if test="${patient.yearOfBirth != null && patient.monthOfBirth != null && patient.dateOfBirth != null}"
                                    >${carlos:forHtmlContent(patient.yearOfBirth)}-${carlos:forHtmlContent(patient.monthOfBirth)}-${carlos:forHtmlContent(patient.dateOfBirth)}</c:if></td>
                                <td>${carlos:forHtmlContent(patient.age)}</td>
                                <td>${carlos:forHtmlContent(patient.rosterStatus)}</td>
                                <td>${carlos:forHtmlContent(providerNames[patient.providerNo])}</td>
                                <td>
                                    <c:choose>
                                        <c:when test="${member.eligible}">
                                            <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgStatusEligibile"/>
                                        </c:when>
                                        <c:otherwise>
                                            <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgStatusIneligibile"/>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </form>
            </c:if>
        </section>
    </div>
    </body>
</html>
