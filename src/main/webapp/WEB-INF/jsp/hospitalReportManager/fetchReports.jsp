<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, see <https://www.gnu.org/licenses/>.

    SPDX-License-Identifier: AGPL-3.0-or-later

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    Purpose:
        Lets anyone who may read hospital reports fetch them from HRM at once, and tells how it ended.

    Parameters:
        Reads only the "hrmFetchReports" request attribute (HrmFetchReportsViewModel) set by
        ViewFetchHrmReportsController, which checks the _hrm right.

    @since 2026-12-25
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="model" value="${requestScope.hrmFetchReports}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.fetch.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container py-3">
    <h1 class="h4 mb-3"><fmt:message key="hrm.fetch.title"/></h1>

    <c:choose>
        <c:when test="${model.outcome() eq 'FETCHED' and model.newReports() eq 0}">
            <div id="hrmFetchOutcome" class="alert alert-success" role="status">
                <fmt:message key="hrm.fetch.outcome.none"><fmt:param value="${model.fetchedAt()}"/></fmt:message>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'FETCHED'}">
            <div id="hrmFetchOutcome" class="alert alert-success" role="status">
                <fmt:message key="hrm.fetch.outcome.new">
                    <fmt:param value="${model.fetchedAt()}"/><fmt:param value="${model.newReports()}"/>
                </fmt:message>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'INCOMPLETE'}">
            <div id="hrmFetchOutcome" class="alert alert-warning" role="alert">
                <fmt:message key="hrm.fetch.outcome.incomplete">
                    <fmt:param value="${model.fetchedAt()}"/><fmt:param value="${model.newReports()}"/>
                </fmt:message>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'FAILED'}">
            <div id="hrmFetchOutcome" class="alert alert-danger" role="alert">
                <fmt:message key="hrm.fetch.outcome.failed"/>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'BUSY'}">
            <div id="hrmFetchOutcome" class="alert alert-info" role="status">
                <fmt:message key="hrm.fetch.outcome.busy"/>
            </div>
        </c:when>
    </c:choose>

    <c:choose>
        <c:when test="${not model.enabled()}">
            <p id="hrmFetchOff"><fmt:message key="hrm.fetch.off"/></p>
        </c:when>
        <c:otherwise>
            <p>
                <fmt:message key="hrm.fetch.explanation"><fmt:param value="${model.intervalMinutes()}"/></fmt:message>
                <c:if test="${not empty model.lastSuccessAt()}">
                    <br/><fmt:message key="hrm.fetch.lastSuccess"><fmt:param value="${model.lastSuccessAt()}"/></fmt:message>
                </c:if>
            </p>
            <c:choose>
                <c:when test="${empty model.nextFetchAt()}">
                    <form id="hrmFetchForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/FetchReports"
                          onsubmit="document.getElementById('hrmFetchButton').disabled = true; document.getElementById('hrmFetchRunning').hidden = false;">
                        <button id="hrmFetchButton" type="submit" class="btn btn-primary"><fmt:message key="hrm.fetch.button"/></button>
                        <p id="hrmFetchRunning" class="mt-2" role="status" hidden><fmt:message key="hrm.fetch.running"/></p>
                    </form>
                </c:when>
                <c:otherwise>
                    <p id="hrmFetchNext"><fmt:message key="hrm.fetch.next"><fmt:param value="${model.nextFetchAt()}"/></fmt:message></p>
                </c:otherwise>
            </c:choose>
        </c:otherwise>
    </c:choose>
    <button type="button" class="btn btn-secondary btn-sm mt-2" onclick="window.close();"><fmt:message key="global.btnClose"/></button>
</main>
</body>
</html>
