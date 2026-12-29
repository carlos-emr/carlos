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

    Ontario DHDR: where ONE ID returns a window after "Connect ONE ID" (issue #3983)

    Purpose:
    ResumeDhdrSearchController forwards here. The page reads nothing about any patient. Its script
    (dhdr-reconnect.js) reads the note the DHDR window kept in sessionStorage before it left:
    when the note is no more than the model's maximum age, the window goes back to the DHDR page
    of that patient, where the usual access check runs and the waiting search is made. With no
    note, or an older one, the page says ONE ID is connected and asks the user to reopen DHDR
    from the chart. See docs/plans/dhdr-integration-3983-plan.md, section 6.5.

    Model (request attribute "model", a DhdrResumeViewModel): the locale, the DHDR page's
    address and the note's maximum age in minutes.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${model.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(model.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="dhdr.resume.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/dhdr/dhdr-reconnect.js"></script>
</head>
<body class="bg-light">
<main id="dhdrResume" class="container py-4"
      data-history-path="${carlos:forHtmlAttribute(model.historyPath)}"
      data-max-age-minutes="${carlos:forHtmlAttribute(model.maxAgeMinutes)}">
    <h1 class="h5 mb-3">
        <i class="fa-solid fa-plug" aria-hidden="true"></i>
        <fmt:message key="dhdr.resume.title"/>
    </h1>
    <div id="dhdrResumeWaiting" class="alert alert-info" role="status">
        <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>
        <fmt:message key="dhdr.resume.msg.returning"/>
    </div>
    <div id="dhdrResumeNothing" class="alert alert-success" role="status" hidden>
        <i class="fa-solid fa-circle-check" aria-hidden="true"></i>
        <fmt:message key="dhdr.resume.msg.connected"/>
    </div>
    <noscript>
        <div class="alert alert-warning" role="alert"><fmt:message key="dhdr.resume.msg.connected"/></div>
    </noscript>
</main>
</body>
</html>
