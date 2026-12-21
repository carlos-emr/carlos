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
--%>
<%--
  Explain a SMART-on-FHIR authorization that ended without approval (session/chart mismatch or
  clinical access paused during CDS maintenance) and return the browser to the validated callback.
  FhirSmartAuthorizeFilter supplies smartDeniedReturn and optional smartDeniedReason ("Paused").
  @since 2026-12-21
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("pageLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${pageLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<c:choose>
    <c:when test="${smartDeniedReason eq 'Paused'}">
        <fmt:message key="smart.denied.titlePaused" var="deniedTitle"/>
        <fmt:message key="smart.denied.msgPaused" var="deniedMessage"/>
    </c:when>
    <c:otherwise>
        <fmt:message key="smart.denied.title" var="deniedTitle"/>
        <fmt:message key="smart.denied.msgMismatch" var="deniedMessage"/>
    </c:otherwise>
</c:choose>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><carlos:encode value="${deniedTitle}"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-5">
    <h1><carlos:encode value="${deniedTitle}"/></h1>
    <p><carlos:encode value="${deniedMessage}"/></p>
    <a id="return-to-client" class="btn btn-secondary"
       href="${carlos:forHtmlAttribute(smartDeniedReturn)}"
       data-redirect-url="${carlos:forHtmlAttribute(smartDeniedReturn)}" rel="noreferrer">
        <fmt:message key="smart.denied.linkReturn"/>
    </a>
</main>
<script defer src="<c:url value='/js/integration/ereferral-ui.js'/>"></script>
</body>
</html>
