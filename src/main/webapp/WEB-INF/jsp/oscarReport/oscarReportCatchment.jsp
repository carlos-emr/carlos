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
    oscarReportCatchment.jsp
    Purpose: Lists rostered patients outside the catchment area with pagination.
    Data (from OntarioReportController):
    - page (CatchmentReportViewModel): rows and previous/next pagination parameters.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.pcnReport"/></title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/report-print.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/catchmentReport.js" defer="defer"/>
</head>
<body>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4>
        <fmt:message key="admin.admin.pcnReport"/>
        <div class="float-end">
            <button type="button" name="print" data-on-click="print-page"
                    class="btn btn-secondary d-print-none report-print-hide">
                <i class="fa-solid fa-print"></i>
                <fmt:message key="global.btnPrint"/>
            </button>
        </div>
    </h4>
</div>

<table class="table table-bordered table-striped table-sm table-hover report-print-table" id="pcnReportTable">
    <thead>
    <tr>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgDemographic"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgSex"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgDOB"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgCity"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgProvince"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgPostal"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgStatus"/></th>
    </tr>
    </thead>
    <tbody>
    <c:forEach var="row" items="${page.rows}">
        <tr>
            <td>${carlos:forHtmlContent(row.lastName)},${carlos:forHtmlContent(row.firstName)}</td>
            <td>${carlos:forHtmlContent(row.sex)}</td>
            <td>${carlos:forHtmlContent(row.dob)}</td>
            <td>${carlos:forHtmlContent(row.city)}</td>
            <td>${carlos:forHtmlContent(row.province)}</td>
            <td>${carlos:forHtmlContent(row.postal)}</td>
            <td>${carlos:forHtmlContent(row.patientStatus)}</td>
        </tr>
    </c:forEach>
    </tbody>
</table>

<nav class="d-print-none report-print-hide" id="pcnPagination">
    <ul class="pagination justify-content-between">
        <li class="page-item <c:if test="${not page.hasPrev}">disabled</c:if>">
            <a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportCatchment?limit1=${carlos:forUriComponent(page.prevOffset)}&amp;limit2=${carlos:forUriComponent(page.limit2)}"
               class="page-link contentLink"
               data-on-click="report.catchment.loadPage"> &larr; Previous Page
            </a>
        </li>
        <li class="page-item <c:if test="${not page.hasNext}">disabled</c:if>">
            <a href="${pageContext.request.contextPath}/oscarReport/ViewOscarReportCatchment?limit1=${carlos:forUriComponent(page.nextOffset)}&amp;limit2=${carlos:forUriComponent(page.limit2)}"
               class="page-link contentLink"
               data-on-click="report.catchment.loadPage"> <fmt:message key="oscarReport.oscarReportCatchment.msgNextPage"/> &rarr;
            </a>
        </li>
    </ul>
</nav>
</body>
</html>