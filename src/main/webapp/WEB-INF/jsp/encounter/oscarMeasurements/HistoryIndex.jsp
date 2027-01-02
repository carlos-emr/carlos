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

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.Index.oldMeasurements"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/encounter/measurementHistoryPrint.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/dataTable.js" defer="defer"/>
    <carlos:script src="/js/encounter/measurements/carlosMeasurementHistory.js" defer="defer"/>
</head>
<body>
<div class="container mt-2">
    <div><source:cdsSourceFields demographicNo="${page.demo}" category="CareElements"/></div>

    <c:if test="${not empty page.errorMessages}">
        <div class="alert alert-danger">
            <carlos:messages value="${page.errorMessages}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <c:if test="${not empty page.infoMessages}">
        <div class="alert alert-info">
            <carlos:messages value="${page.infoMessages}" cssClass="infoMessage"/>
        </div>
    </c:if>

    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom" id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-solid fa-chart-line" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="encounter.Index.oldMeasurements"/></span>
        </div>
    </div>

    <div class="bg-light border rounded p-3">

        <p class="text-muted mb-3"><fmt:message key="encounter.oscarMeasurements.oldmesurementindex"/></p>

        <table id="measurementsHistoryTbl" class="table table-striped table-hover table-sm"
               data-start="data-table"
               data-searching="true"
               data-page-length="25"
               data-language="${carlos:forJsonAttribute(page.dataTablesLanguage)}">
            <thead>
                <tr>
                    <th scope="col"><fmt:message key="encounter.oscarMeasurements.displayHistory.headingType"/></th>
                    <th scope="col"><fmt:message key="encounter.oscarMeasurements.typedescription"/></th>
                    <th scope="col"></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="data" items="${page.rows}">
                    <tr>
                        <td><carlos:encode value="${data.type}"/></td>
                        <td><carlos:encode value="${data.typeDescription}"/></td>
                        <td>
                            <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(data.historyUrl)}"
                               data-on-click="measurements.historyPopup"
                               data-popup-height="300"
                               data-popup-width="800">
                                <fmt:message key="encounter.oscarMeasurements.historyIndex.btnMore"/>
                            </a>
                        </td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>

        <div class="mt-3 noprint d-flex gap-2">
            <button type="button" class="btn btn-secondary" data-on-click="print-page">
                <fmt:message key="global.btnPrint"/>
            </button>
            <button type="button" class="btn btn-secondary" data-on-click="close-window">
                <fmt:message key="global.btnClose"/>
            </button>
        </div>

        <c:if test="${not empty page.type}">
            <input type="hidden" name="type" value="${carlos:forHtmlAttribute(page.type)}"/>
        </c:if>

    </div>

</div>
</body>
</html>
