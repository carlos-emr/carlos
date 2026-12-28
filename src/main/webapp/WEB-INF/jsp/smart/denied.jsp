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
  Explain why CARLOS ended a SMART-on-FHIR authorization. The browser stays here until the clinician
  presses the button, which returns to the validated callback with the refusal.
  FhirSmartAuthorizeFilter supplies smartDeniedReturn and smartDeniedReason: Paused (maintenance),
  Mfa (signed in without MFA), OneId (ONE ID sign-in ended), OtherUser or Chart.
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
        <c:choose>
            <c:when test="${smartDeniedReason eq 'Mfa'}">
                <fmt:message key="smart.denied.msgMfa" var="deniedMessage"/>
            </c:when>
            <c:when test="${smartDeniedReason eq 'OneId'}">
                <fmt:message key="smart.denied.msgOneId" var="deniedMessage"/>
            </c:when>
            <c:when test="${smartDeniedReason eq 'OtherUser'}">
                <fmt:message key="smart.denied.msgOtherUser" var="deniedMessage"/>
            </c:when>
            <c:otherwise>
                <fmt:message key="smart.denied.msgChart" var="deniedMessage"/>
            </c:otherwise>
        </c:choose>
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
       href="${carlos:forHtmlAttribute(smartDeniedReturn)}" rel="noreferrer">
        <fmt:message key="smart.denied.linkReturn"/>
    </a>
</main>
</body>
</html>
