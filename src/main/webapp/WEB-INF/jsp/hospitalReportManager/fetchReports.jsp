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
        Reads only the "hrmFetchReports" request attribute (HrmFetchReportsViewModel) of HrmFetchController.

    @since 2026-12-25
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="model" value="${requestScope.hrmFetchReports}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.fetch.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/hospitalReportManager/fetchReports.js" defer="defer"/>
</head>
<body class="bg-light">
<main class="container py-3">
    <h1 class="h4 mb-3"><fmt:message key="hrm.fetch.title"/></h1>

    <c:choose>
        <c:when test="${model.outcome() eq 'FETCHED' and model.newReports() eq 0}">
            <fmt:message key="hrm.fetch.outcome.none" var="fetchOutcomeText"><fmt:param value="${model.fetchedAt()}"/></fmt:message>
            <div id="hrmFetchOutcome" class="alert alert-success" role="status">
                <carlos:encode value="${fetchOutcomeText}"/>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'FETCHED'}">
            <fmt:message key="hrm.fetch.outcome.new" var="fetchOutcomeText">
                <fmt:param value="${model.fetchedAt()}"/><fmt:param value="${model.newReports()}"/>
            </fmt:message>
            <div id="hrmFetchOutcome" class="alert alert-success" role="status">
                <carlos:encode value="${fetchOutcomeText}"/>
            </div>
        </c:when>
        <c:when test="${model.outcome() eq 'INCOMPLETE'}">
            <fmt:message key="hrm.fetch.outcome.incomplete" var="fetchOutcomeText">
                <fmt:param value="${model.fetchedAt()}"/><fmt:param value="${model.newReports()}"/>
            </fmt:message>
            <div id="hrmFetchOutcome" class="alert alert-warning" role="alert">
                <carlos:encode value="${fetchOutcomeText}"/>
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
                <fmt:message key="hrm.fetch.explanation" var="fetchExplanationText"><fmt:param value="${model.intervalMinutes()}"/></fmt:message>
                <carlos:encode value="${fetchExplanationText}"/>
                <c:if test="${not empty model.lastSuccessAt()}">
                    <fmt:message key="hrm.fetch.lastSuccess" var="fetchLastSuccessText"><fmt:param value="${model.lastSuccessAt()}"/></fmt:message>
                    <br/><carlos:encode value="${fetchLastSuccessText}"/>
                </c:if>
            </p>
            <c:choose>
                <c:when test="${empty model.nextFetchAt()}">
                    <form id="hrmFetchForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/FetchReports"
                          data-on-submit="hrm.fetch.submit">
                        <button id="hrmFetchButton" type="submit" class="btn btn-primary"><fmt:message key="hrm.fetch.button"/></button>
                        <p id="hrmFetchRunning" class="mt-2" role="status" hidden><fmt:message key="hrm.fetch.running"/></p>
                    </form>
                </c:when>
                <c:otherwise>
                    <fmt:message key="hrm.fetch.next" var="fetchNextText"><fmt:param value="${model.nextFetchAt()}"/></fmt:message>
                    <p id="hrmFetchNext"><carlos:encode value="${fetchNextText}"/></p>
                </c:otherwise>
            </c:choose>
        </c:otherwise>
    </c:choose>
    <button type="button" class="btn btn-secondary btn-sm mt-2" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
</main>
</body>
</html>
