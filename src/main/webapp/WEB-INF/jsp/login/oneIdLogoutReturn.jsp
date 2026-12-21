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

    Passive Ontario ONE ID Logout Return Page (session="false", script-free)
    @since 2026-12-05
--%>
<%@ page session="false" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.logoutReturn.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-5" style="max-width: 600px;">
    <div class="card shadow-sm">
        <div class="card-header bg-secondary text-white">
            <h1 class="h5 mb-0"><fmt:message key="oneid.logoutReturn.heading"/></h1>
        </div>
        <div class="card-body">
            <ul class="list-group mb-3">
                <li class="list-group-item d-flex justify-content-between">
                    <span><fmt:message key="oneid.logoutReturn.localStatus"/></span>
                    <span class="badge bg-success"><fmt:message key="oneid.logoutReturn.localComplete"/></span>
                </li>
                <li class="list-group-item d-flex justify-content-between">
                    <span><fmt:message key="oneid.logoutReturn.revocationStatus"/></span>
                    <span class="badge bg-info text-dark">
                        <carlos:encode value="${oneIdLogoutState.revocationStatus()}" context="html"/>
                    </span>
                </li>
                <li class="list-group-item d-flex justify-content-between">
                    <span><fmt:message key="oneid.logoutReturn.brokerStatus"/></span>
                    <span class="badge bg-secondary">
                        <carlos:encode value="${oneIdLogoutState.brokerLogoutStatus()}" context="html"/>
                    </span>
                </li>
            </ul>
            <p class="small text-muted"><fmt:message key="oneid.logoutReturn.federatedIdpNotice"/></p>
            <a class="btn btn-primary" href="${pageContext.request.contextPath}/index"><fmt:message key="oneid.logout.returnToLogin"/></a>
        </div>
    </div>
</main>
</body>
</html>
