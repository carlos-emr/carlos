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
  econsultLaunchUrl (when READY).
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
        <c:otherwise>
            <div class="alert alert-warning" role="alert">
                <fmt:message key="smart.launch.resume.unavailable"/>
            </div>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
