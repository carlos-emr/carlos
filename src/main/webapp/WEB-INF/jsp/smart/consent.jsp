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
  Confirm a pending SMART-on-FHIR v2.0 EHR launch authorization with the signed-in clinician.
  The page names the patient of the launch and says in plain words what the application may do, for
  which patients and for how long. FhirSmartAuthorizeFilter supplies smartClient, smartProvider,
  smartPatient, smartPatientBirthDate (empty when not recorded), smartSummary (SmartConsentSummary),
  smartLifetime and smartRequest.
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
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="smart.consent.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
</head>
<body>
<main class="container py-5">
    <h1><fmt:message key="smart.consent.title"/></h1>
    <p><fmt:message key="smart.consent.msgAllow">
        <fmt:param value="${carlos:forHtml(smartClient)}"/>
        <fmt:param value="${carlos:forHtml(smartProvider)}"/>
    </fmt:message></p>
    <p id="smartPatient">
        <fmt:message key="smart.consent.labelPatient"/> <strong><carlos:encode value="${smartPatient}"/></strong>
        <c:if test="${not empty smartPatientBirthDate}">
            <br><fmt:message key="smart.consent.labelBirthDate"/> <strong><carlos:encode value="${smartPatientBirthDate}"/></strong>
        </c:if>
    </p>
    <c:forEach items="allPatients,thisPatient,clinic" var="group">
        <c:if test="${not empty smartSummary[group]}">
            <div id="${carlos:forHtmlAttribute(group)}" class="${group eq 'allPatients' ? 'alert alert-warning' : 'mb-3'}">
                <fmt:message key="smart.consent.group.${group}"/>
                <ul class="mb-0">
                    <c:forEach items="${smartSummary[group]}" var="entry">
                        <li><fmt:message key="${entry.recordKey}"/>: <c:forEach items="${entry.actionKeys}" var="action" varStatus="each"><c:if test="${not each.first}">, </c:if><fmt:message key="${action}"/></c:forEach></li>
                    </c:forEach>
                </ul>
            </div>
        </c:if>
    </c:forEach>
    <c:if test="${smartSummary.identity or smartSummary.openChart}">
        <div id="smartSignIn" class="mb-3">
            <fmt:message key="smart.consent.group.signIn"/>
            <ul class="mb-0">
                <c:if test="${smartSummary.identity}"><li><fmt:message key="smart.consent.identity"/></li></c:if>
                <c:if test="${smartSummary.openChart}"><li><fmt:message key="smart.consent.openChart"/></li></c:if>
            </ul>
        </div>
    </c:if>
    <p id="smartLifetime">
        <fmt:message key="smart.consent.lifetime"><fmt:param value="${carlos:forHtml(smartLifetime)}"/></fmt:message>
        <c:if test="${smartSummary.stayConnected}"><fmt:message key="smart.consent.stayConnected"/></c:if>
    </p>
    <form method="post" action="<c:url value='/smart/consent'/>">
        <c:if test="${not empty smartCsrfName and not empty smartCsrfToken}">
            <input type="hidden" name="${carlos:forHtmlAttribute(smartCsrfName)}" value="${carlos:forHtmlAttribute(smartCsrfToken)}">
        </c:if>
        <input type="hidden" name="request" value="${carlos:forHtmlAttribute(smartRequest)}">
        <button type="submit" class="btn btn-outline-secondary" name="decision" value="deny">
            <fmt:message key="smart.consent.btnDeny"/>
        </button>
        <button type="submit" class="btn btn-primary" name="decision" value="approve">
            <fmt:message key="smart.consent.btnApprove"/>
        </button>
    </form>
</main>
</body>
</html>
