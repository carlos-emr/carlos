<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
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

    Ontario ONE ID Controlled Status / Error Page (session="false")
    @since 2026-12-05
--%>
<%@ page session="false" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.status.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-5" style="max-width: 560px;">
    <div class="card shadow-sm">
        <div class="card-header bg-warning-subtle">
            <h1 class="h5 mb-0"><fmt:message key="oneid.status.heading"/></h1>
        </div>
        <div class="card-body">
            <c:choose>
                <c:when test="${not empty oneIdStatusMessageKey}">
                    <p><fmt:message key="${oneIdStatusMessageKey}"/></p>
                </c:when>
                <c:otherwise>
                    <p><fmt:message key="oneid.status.genericMessage"/></p>
                </c:otherwise>
            </c:choose>
            <c:if test="${not empty oneIdSupportRef}">
                <p class="mb-3">
                    <strong><fmt:message key="oneid.status.supportRefLabel"/>:</strong>
                    <code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>
                </p>
            </c:if>
            <c:choose>
                <c:when test="${oneIdSessionOpen}">
                    <p id="oneIdSessionOpen"><fmt:message key="oneid.status.sessionOpen"/></p>
                    <c:if test="${oneIdAccountPageAllowed}">
                        <a class="btn btn-primary" href="${pageContext.request.contextPath}/provider/oneIdAccount"><fmt:message key="oneid.status.toAccountPage"/></a>
                    </c:if>
                    <a class="btn ${oneIdAccountPageAllowed ? 'btn-outline-primary' : 'btn-primary'}" href="${pageContext.request.contextPath}/provider/providercontrol"><fmt:message key="oneid.status.toSchedule"/></a>
                </c:when>
                <c:otherwise>
                    <a class="btn btn-primary" href="${pageContext.request.contextPath}/index"><fmt:message key="oneid.logout.returnToLogin"/></a>
                </c:otherwise>
            </c:choose>
        </div>
    </div>
</main>
</body>
</html>
