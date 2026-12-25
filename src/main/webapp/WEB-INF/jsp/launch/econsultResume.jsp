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
  Handles OneIdReturnDestination.ECONSULT_RESUME (/econsult/resume) after ONE ID step-up.
  EConsultResume2Action supplies econsultResumeLocale, econsultResumeStatus, and validated
  econsultLaunchUrl (when READY). Also the page EConsult2Action (/econsult) shows when the patient
  could not be set in Ontario Health's context service or the clinician signed in without MFA:
  econsultErrorCategory says why, and econsultMissingItems names what the chart lacks.
  @since 2026-12-21
--%>
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${econsultResumeLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(econsultResumeLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="smart.launch.resume.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
    <script src="<c:url value='/csrfguard'/>"></script>
</head>
<body class="bg-light">
<main class="container py-5">
    <h1 class="h4 mb-3"><fmt:message key="smart.launch.resume.title"/></h1>
    <c:choose>
        <c:when test="${econsultResumeStatus eq 'READY' and not empty econsultLaunchUrl}">
            <div class="alert alert-info" role="status">
                <fmt:message key="smart.launch.resume.ready"/>
            </div>
            <a id="continue-launch" class="btn btn-primary"
               href="${carlos:forHtmlAttribute(econsultLaunchUrl)}" rel="noreferrer">
                <fmt:message key="smart.launch.resume.continue"/>
            </a>
        </c:when>
        <c:when test="${econsultResumeStatus eq 'STEP_UP_REQUIRED'}">
            <div class="alert alert-info" role="status">
                <fmt:message key="smart.launch.stepup.notice"/>
            </div>
            <form id="econsult-stepup-form" method="post" action="<c:url value='/oneId/connect'/>">
                <input type="hidden" name="returnDestination"
                       value="${carlos:forHtmlAttribute(empty econsultStepUpDestination ? 'ECONSULT_RESUME' : econsultStepUpDestination)}">
                <button type="submit" class="btn btn-primary">
                    <fmt:message key="smart.launch.stepup.btn"/>
                </button>
            </form>
        </c:when>
        <c:when test="${econsultResumeStatus eq 'CONNECTED'}">
            <div class="alert alert-success" role="status">
                <fmt:message key="smart.launch.resume.connected"/>
            </div>
        </c:when>
        <c:when test="${econsultErrorCategory eq 'PATIENT_CONTEXT_INCOMPLETE'}">
            <div class="alert alert-warning" role="alert">
                <p><fmt:message key="smart.launch.patient.incomplete"/></p>
                <ul>
                    <c:forEach var="item" items="${econsultMissingItems}">
                        <li><fmt:message key="smart.launch.patient.item.${item}"/></li>
                    </c:forEach>
                </ul>
                <p class="mb-0"><fmt:message key="smart.launch.patient.incomplete.action"/></p>
            </div>
        </c:when>
        <c:when test="${econsultErrorCategory eq 'USER_CONTEXT_INCOMPLETE'}">
            <div class="alert alert-warning" role="alert">
                <p><fmt:message key="smart.launch.user.incomplete"/></p>
                <ul>
                    <c:forEach var="item" items="${econsultMissingItems}">
                        <li><fmt:message key="dhdr.history.consent.item.${item}"/></li>
                    </c:forEach>
                </ul>
                <p class="mb-0"><fmt:message key="smart.launch.user.incomplete.action"/></p>
            </div>
        </c:when>
        <c:when test="${econsultErrorCategory eq 'CONTEXT_SERVICE_NOT_SET_UP'}">
            <div class="alert alert-warning" role="alert">
                <p><fmt:message key="smart.launch.context.notSetUp"/></p>
                <ul>
                    <c:forEach var="item" items="${econsultMissingItems}">
                        <li><fmt:message key="${item eq 'GATEWAY_SETTINGS' ? 'smart.launch.context.gatewaySettings' : 'dhdr.history.consent.setup.cms.'.concat(item)}"/></li>
                    </c:forEach>
                </ul>
                <p class="mb-0"><fmt:message key="smart.launch.context.notSetUp.action"/></p>
            </div>
        </c:when>
        <c:when test="${econsultErrorCategory eq 'PATIENT_CONTEXT_NOT_CONFIRMED'}">
            <div class="alert alert-warning" role="alert">
                <fmt:message key="smart.launch.patient.notConfirmed"/>
            </div>
            <%-- A new ONE ID connection has its own context, which holds no other patient. --%>
            <form id="econsult-reconnect-form" method="post" action="<c:url value='/oneId/connect'/>">
                <input type="hidden" name="returnDestination" value="ECONSULT_RESUME">
                <button type="submit" class="btn btn-outline-primary">
                    <fmt:message key="smart.launch.stepup.btn"/>
                </button>
            </form>
        </c:when>
        <c:when test="${econsultErrorCategory eq 'NATIVE_MFA_REQUIRED'}">
            <div class="alert alert-warning" role="alert">
                <fmt:message key="smart.denied.msgMfa"/>
            </div>
        </c:when>
        <c:otherwise>
            <div class="alert alert-warning" role="alert">
                <fmt:message key="smart.launch.resume.unavailable"/>
            </div>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
