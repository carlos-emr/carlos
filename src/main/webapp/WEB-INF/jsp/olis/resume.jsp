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
    Handles OneIdReturnDestination.OLIS_RESUME (/olis/resume) after ONE ID step-up / reconnect.
    Reads the waiting search note from window.sessionStorage (holding only demographicNo and
    non-PHI filter metadata) and redirects back to /olis/search.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${olisLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(olisLocale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="olis.resume.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/olis-resume.js"></script>
</head>
<body class="bg-light">
<main id="olisResume" class="container py-4"
      data-search-path="${carlos:forHtmlAttribute(olisSearchPath)}"
      data-max-age-minutes="${carlos:forHtmlAttribute(olisMaxAgeMinutes)}">
    <h1 class="h5 mb-3">
        <i class="fa-solid fa-plug me-2" aria-hidden="true"></i>
        <fmt:message key="olis.resume.title"/>
    </h1>
    <div id="olisResumeWaiting" class="alert alert-info" role="status">
        <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>
        <fmt:message key="olis.resume.msg.returning"/>
    </div>
    <div id="olisResumeNothing" class="alert alert-success" role="status" hidden>
        <i class="fa-solid fa-circle-check me-2" aria-hidden="true"></i>
        <fmt:message key="olis.resume.msg.connected"/>
    </div>
    <noscript>
        <div class="alert alert-warning" role="alert"><fmt:message key="olis.resume.msg.connected"/></div>
    </noscript>
</main>
</body>
</html>
