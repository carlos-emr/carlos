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
  The page on the way to eConsult. EConsultController (/econsult) shows it when ONE ID must be connected
  or its organization chosen (econsultResumeStatus), and when the patient could not be set in Ontario
  Health's context service or the clinician signed in without MFA (econsultErrorCategory says why,
  econsultMissingItems names what the chart, the user's own record or the server's settings lack).
  /econsultContinue shows it when the window has come back from ONE ID and can go on (status CONTINUE;
  the button asks /econsult for the launch, so nothing is prepared while the page waits). It names the
  patient. Its script notes the launch in the window before the window leaves for ONE ID.
  EConsultLaunchController (/econsult/resume, where ONE ID returns the window) shows it with the status
  CONNECTED and no patient: the script then sends the window to /econsultContinue for its own patient.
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
    <script defer src="<c:url value='/share/javascript/econsult-resume.js'/>"></script>
</head>
<body class="bg-light">
<main id="econsultLaunch" class="container py-5"
      data-demographic-no="${carlos:forHtmlAttribute(econsultDemographicNo)}"
      data-encounter-id="${carlos:forHtmlAttribute(econsultEncounterId)}"
      data-service-request-id="${carlos:forHtmlAttribute(econsultServiceRequestId)}">
    <h1 class="h4 mb-3"><fmt:message key="smart.launch.resume.title"/></h1>
    <c:if test="${not empty econsultPatientName}">
        <p id="econsult-patient">
            <fmt:message key="smart.launch.patient.label"/>
            <strong><carlos:encode value="${econsultPatientName}"/></strong>
        </p>
    </c:if>
    <c:choose>
        <c:when test="${econsultResumeStatus eq 'CONTINUE'}">
            <c:url var="econsultContinueUrl" value="/econsult">
                <c:param name="demographicNo" value="${econsultDemographicNo}"/>
                <c:if test="${not empty econsultEncounterId}">
                    <c:param name="encounterId" value="${econsultEncounterId}"/>
                </c:if>
                <c:if test="${not empty econsultServiceRequestId}">
                    <c:param name="serviceRequestId" value="${econsultServiceRequestId}"/>
                </c:if>
            </c:url>
            <div class="alert alert-info" role="status">
                <fmt:message key="smart.launch.resume.ready"/>
            </div>
            <a id="continue-launch" class="btn btn-primary"
               href="${carlos:forHtmlAttribute(econsultContinueUrl)}" rel="noreferrer">
                <fmt:message key="smart.launch.resume.continue"/>
            </a>
        </c:when>
        <c:when test="${econsultResumeStatus eq 'STEP_UP_REQUIRED'}">
            <div class="alert alert-info" role="status">
                <fmt:message key="smart.launch.stepup.notice"/>
            </div>
            <form id="econsult-stepup-form" data-econsult-leave method="post" action="<c:url value='/oneId/connect'/>">
                <input type="hidden" name="returnDestination"
                       value="${carlos:forHtmlAttribute(empty econsultStepUpDestination ? 'ECONSULT_RESUME' : econsultStepUpDestination)}">
                <button type="submit" class="btn btn-primary">
                    <fmt:message key="smart.launch.stepup.btn"/>
                </button>
            </form>
        </c:when>
        <c:when test="${econsultResumeStatus eq 'AUTHORITY_PENDING'}">
            <div class="alert alert-info" role="status">
                <fmt:message key="smart.launch.organisation.notice"/>
            </div>
            <a id="econsult-choose-organisation" class="btn btn-primary" data-econsult-leave
               href="<c:url value='/oneId/uaoSelect'/>">
                <fmt:message key="smart.launch.organisation.btn"/>
            </a>
        </c:when>
        <c:when test="${econsultResumeStatus eq 'CONNECTED'}">
            <div id="econsultResume" data-max-age-minutes="15"
                 data-econsult-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/econsultContinue">
                <div id="econsultResumeWaiting" class="alert alert-info" role="status">
                    <fmt:message key="smart.launch.resume.returning"/>
                </div>
                <div id="econsultResumeNothing" class="alert alert-success" role="status" hidden>
                    <fmt:message key="smart.launch.resume.connected"/>
                </div>
                <noscript>
                    <div class="alert alert-warning" role="alert"><fmt:message key="smart.launch.resume.connected"/></div>
                </noscript>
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
            <form id="econsult-reconnect-form" data-econsult-leave method="post" action="<c:url value='/oneId/connect'/>">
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
