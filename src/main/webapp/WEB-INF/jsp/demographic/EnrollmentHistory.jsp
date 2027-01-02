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
    Displays a patient's current enrollment status and deduplicated archive history.
    Model attribute: page (EnrollmentHistoryViewModel).
    Access control: MasterRecordWindowController enforces _demographic read access for the patient.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title><fmt:message key="demographic.enrollementhistory.enrollmentHistory"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/dataTable.js" defer="defer"/>
</head>
<body>
<div class="container mt-2">

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom" id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-solid fa-file-medical"></i>
            <span class="fw-semibold"><fmt:message key="demographic.enrollementhistory.enrollmentHistory"/></span>
        </div>
        <div class="text-muted small">
            <carlos:encode value="${page.formattedName}" context="html"/>
            (<carlos:encode value="${page.formattedDob}" context="html"/>)
        </div>
    </div>

    <div class="bg-light border rounded p-3">

        <c:if test="${page.hasEnrollmentStatus}">
            <h5 class="mb-3"><fmt:message key="demographic.enrollementhistory.currentEnrollmentStatus"/></h5>
            <dl class="row mb-4">
                <dt class="col-sm-4"><fmt:message key="demographic.enrollementhistory.status"/>:</dt>
                <dd class="col-sm-8">
                    <c:choose>
                        <c:when test="${page.currentRosterStatus eq 'RO'}"><fmt:message key="demographic.enrollementhistory.Rostered"/></c:when>
                        <c:when test="${page.currentRosterStatus eq 'TE'}"><fmt:message key="demographic.enrollementhistory.terminated"/></c:when>
                        <c:when test="${page.currentRosterStatus eq 'FS'}"><fmt:message key="demographic.enrollementhistory.feeforservice"/></c:when>
                        <c:otherwise><carlos:encode value="${page.currentRosterStatus}" context="html"/></c:otherwise>
                    </c:choose>
                </dd>

                <c:if test="${page.currentRosterStatus eq 'RO' or page.currentRosterStatus eq 'TE'}">
                    <dt class="col-sm-4"><fmt:message key="demographic.enrollementhistory.dateRostered"/>:</dt>
                    <dd class="col-sm-8"><carlos:encode value="${page.currentRosterDate}" context="html"/></dd>
                    <dt class="col-sm-4"><fmt:message key="demographic.enrollementhistory.enrolledTo"/>:</dt>
                    <dd class="col-sm-8"><carlos:encode value="${page.currentEnrolledToName}" context="html"/></dd>
                </c:if>

                <c:if test="${page.currentRosterStatus eq 'TE'}">
                    <dt class="col-sm-4"><fmt:message key="demographic.enrollementhistory.dateTerminated"/>:</dt>
                    <dd class="col-sm-8"><carlos:encode value="${page.currentTermDate}" context="html"/></dd>
                    <dt class="col-sm-4"><fmt:message key="demographic.enrollementhistory.terminationReason"/>:</dt>
                    <dd class="col-sm-8"><carlos:encode value="${page.currentTermReason}" context="html"/></dd>
                </c:if>
            </dl>
        </c:if>

        <h5 class="mb-3"><fmt:message key="demographic.enrollementhistory.patientEnrollmentHistory"/></h5>

        <c:choose>
            <c:when test="${not empty page.historyRows}">
                <table id="enrollmentHistoryTbl" class="table table-striped table-hover table-sm"
                       data-start="data-table"
                       data-searching="false"
                       data-page-length="25"
                       data-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json">
                    <thead>
                        <tr>
                            <th><fmt:message key="demographic.enrollementhistory.dateOfRecord"/></th>
                            <th><fmt:message key="demographic.enrollementhistory.status"/></th>
                            <th><fmt:message key="demographic.enrollementhistory.enrolledTo"/></th>
                            <th><fmt:message key="demographic.enrollementhistory.dateRostered"/></th>
                            <th><fmt:message key="demographic.enrollementhistory.dateTerminated"/></th>
                            <th><fmt:message key="demographic.enrollementhistory.terminationReason"/></th>
                        </tr>
                    </thead>
                    <tbody>
                        <c:forEach items="${page.historyRows}" var="row">
                            <tr>
                                <td><carlos:encode value="${row.dateOfRecord}" context="html"/></td>
                                <td>
                                    <c:choose>
                                        <c:when test="${row.rosterStatusCode eq 'RO'}"><fmt:message key="demographic.enrollementhistory.Rostered"/></c:when>
                                        <c:when test="${row.rosterStatusCode eq 'TE'}"><fmt:message key="demographic.enrollementhistory.terminated"/></c:when>
                                        <c:when test="${row.rosterStatusCode eq 'FS'}"><fmt:message key="demographic.enrollementhistory.feeforservice"/></c:when>
                                        <c:otherwise><carlos:encode value="${row.rosterStatusCode}" context="html"/></c:otherwise>
                                    </c:choose>
                                </td>
                                <td><carlos:encode value="${row.enrolledTo}" context="html"/></td>
                                <td><carlos:encode value="${row.dateRostered}" context="html"/></td>
                                <td><carlos:encode value="${row.dateTerminated}" context="html"/></td>
                                <td><carlos:encode value="${row.terminationReason}" context="html"/></td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </c:when>
            <c:otherwise>
                <p class="text-muted"><fmt:message key="demographic.enrollementhistory.noEnrollmentDataFound"/></p>
            </c:otherwise>
        </c:choose>

        <div class="mt-3">
            <button type="button" class="btn btn-secondary" data-on-click="close-window">
                <fmt:message key="global.btnClose"/>
            </button>
        </div>

    </div>

</div>
</body>
</html>
