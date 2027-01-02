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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="lab.cumulativeLab3.unknownFlag" var="unknownFlag"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <title><fmt:message key="lab.cumulativeLab3.pageTitle"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/searchBox.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/share/css/transitions.css"/>
    <carlos:stylesheet href="/css/lab/cumulativeLabValues3.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<div class="d-flex align-items-center justify-content-between mb-2 pb-2 border-bottom">
    <span class="fw-semibold small"><carlos:encode value="${page.patientNameAge}"/></span>
    <span class="small text-muted">
        <a href="${ctx}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
        &nbsp;|&nbsp;
        <a href="${ctx}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
    </span>
</div>

<div class="table-responsive">
    <p class="alert alert-info" data-carlos-lab-grid-scope="measurements">
        <fmt:message key="lab.measurementGrid.scope"/>
    </p>
    <table id="cumulativeLabTable" class="table table-sm table-bordered table-hover">
        <thead class="table-light">
        <tr>
            <th scope="col"><fmt:message key="lab.cumulativeLab3.colTest"/></th>
            <th scope="col"><fmt:message key="lab.cumulativeLab3.colLatestValue"/></th>
            <th scope="col"><fmt:message key="lab.cumulativeLab3.colLastDone"/></th>
            <c:forEach items="${page.dateHeaders}" var="dateEntry">
                <th scope="col">
                    <a href="${carlos:forHtmlAttribute(dateEntry.reportUrl)}"
                       data-seg-id="${carlos:forHtmlAttribute(dateEntry.id)}"
                       title="${carlos:forHtmlAttribute(dateEntry.rawDate)}"
                       data-on-click="open-window"
                       data-window="labreport"
                       data-window-size="960x660">
                        <carlos:encode value="${dateEntry.formattedDate}"/>
                    </a>
                </th>
            </c:forEach>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.rows}" var="row">
            <c:choose>
                <c:when test="${row.section}">
                    <tr class="lab-section-header">
                        <td colspan="${carlos:forHtmlAttribute(page.columnCount)}">
                            <c:choose>
                                <c:when test="${row.blankSection}">&nbsp;</c:when>
                                <c:otherwise><carlos:encode value="${row.testName}"/></c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <tr>
                        <td><carlos:encode value="${row.testName}"/></td>
                        <td class="abn-${carlos:forHtmlAttribute(row.latestAbn)}"><carlos:encode value="${row.latestValue}"/><c:if test="${row.latestUnknownFlag}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if></td>
                        <td><carlos:encode value="${row.latestDate}"/></td>
                        <c:forEach items="${row.cells}" var="cell">
                            <td class="abn-${carlos:forHtmlAttribute(cell.abn)}"><carlos:encode value="${cell.value}"/><c:if test="${cell.unknownFlag}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if></td>
                        </c:forEach>
                    </tr>
                </c:otherwise>
            </c:choose>
        </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
