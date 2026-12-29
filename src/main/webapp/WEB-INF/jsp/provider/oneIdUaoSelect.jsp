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

    Ontario ONE ID Under Authority Of (UAO) Selection Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.uaoSelect.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-5" style="max-width: 600px;">
    <div class="card shadow-sm">
        <div class="card-header bg-primary text-white">
            <h1 class="h5 mb-0"><fmt:message key="oneid.uaoSelect.heading"/></h1>
        </div>
        <div class="card-body">
            <c:if test="${not empty oneIdUaoError}">
                <div class="alert alert-danger" role="alert">
                    <carlos:encode value="${oneIdUaoError}" context="html"/>
                </div>
            </c:if>
            <p><fmt:message key="oneid.uaoSelect.instructions"/></p>
            <form id="oneIdUaoSelectForm" method="post" action="${pageContext.request.contextPath}/oneId/uaoSelect"
                  data-carlos-context="<carlos:encode value='${pageContext.request.contextPath}' context='htmlAttribute'/>">
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <div class="mb-3">
                    <label class="form-label" for="selectedUaoUpi"><fmt:message key="oneid.uaoSelect.organizationLabel"/></label>
                    <select id="selectedUaoUpi" name="selectedUaoUpi" class="form-select" required>
                        <c:forEach var="opt" items="${oneIdUaoOptions}">
                            <option value="<carlos:encode value='${opt.uaoUpi()}' context='htmlAttribute'/>">
                                <carlos:encode value="${opt.friendlyName()}" context="html"/>
                                (<carlos:encode value="${opt.uaoUpi()}" context="html"/>)
                            </option>
                        </c:forEach>
                    </select>
                </div>
                <button type="submit" class="btn btn-primary"><fmt:message key="oneid.uaoSelect.continueButton"/></button>
            </form>
        </div>
    </div>
</main>
<%-- A signed-in user who changes organisation may have a provincial viewlet open in another
     window; this tells that window, so it can close the viewlet first. It is left out while a
     ONE ID sign-in is still pending: there is no such window then, and the script's path is
     not served before sign-in. --%>
<c:if test="${oneIdAnnounceSwitch eq true}">
    <script src="${pageContext.request.contextPath}/share/javascript/oneIdOrganisationSwitchAnnounce.js"></script>
</c:if>
</body>
</html>
