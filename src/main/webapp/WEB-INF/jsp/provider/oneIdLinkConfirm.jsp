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

    Ontario ONE ID First-Time Account Link Confirmation Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.linkConfirm.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-5" style="max-width: 600px;">
    <div class="card shadow-sm">
        <div class="card-header bg-primary text-white">
            <h1 class="h5 mb-0"><fmt:message key="oneid.linkConfirm.heading"/></h1>
        </div>
        <div class="card-body">
            <c:if test="${not empty oneIdLinkError}">
                <div class="alert alert-danger" role="alert">
                    <carlos:encode value="${oneIdLinkError}" context="html"/>
                </div>
            </c:if>
            <p><fmt:message key="oneid.linkConfirm.instructions"/></p>
            <dl class="row mb-3">
                <dt class="col-sm-5"><fmt:message key="oneid.linkConfirm.localAccountLabel"/></dt>
                <dd class="col-sm-7"><carlos:encode value="${oneIdLocalUserName}" context="html"/></dd>
                <dt class="col-sm-5"><fmt:message key="oneid.linkConfirm.providerLabel"/></dt>
                <dd class="col-sm-7"><carlos:encode value="${oneIdLocalProviderName}" context="html"/></dd>
                <dt class="col-sm-5"><fmt:message key="oneid.linkConfirm.subjectFingerprintLabel"/></dt>
                <dd class="col-sm-7"><code><carlos:encode value="${oneIdSubjectFingerprint}" context="html"/></code></dd>
                <c:if test="${not empty oneIdUpstreamIdp}">
                    <dt class="col-sm-5"><fmt:message key="oneid.linkConfirm.upstreamIdpLabel"/></dt>
                    <dd class="col-sm-7"><carlos:encode value="${oneIdUpstreamIdp}" context="html"/></dd>
                </c:if>
                <dt class="col-sm-5"><fmt:message key="oneid.linkConfirm.endsAtLabel"/></dt>
                <dd class="col-sm-7"><fmt:formatDate value="${oneIdLinkEndsAt}" type="time" timeStyle="short"/></dd>
            </dl>
            <c:if test="${oneIdLinkNeedsOperator}">
                <div class="alert alert-info" role="status">
                    <h2 class="h6"><fmt:message key="oneid.linkConfirm.needsOperatorHeading"/></h2>
                    <p><fmt:message key="oneid.linkConfirm.needsOperatorText"/></p>
                    <p><fmt:message key="oneid.linkConfirm.needsOperatorSteps"/></p>
                    <p class="mb-0">
                        <strong><fmt:message key="oneid.linkConfirm.checkCodeLabel"/>:</strong>
                        <code class="fs-5"><carlos:encode value="${oneIdLinkCheckCode}" context="html"/></code>
                    </p>
                </div>
            </c:if>
            <form method="post" action="${pageContext.request.contextPath}/oneId/linkConfirm" autocomplete="off">
                <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='${oneIdFormSubmissionToken}' context='htmlAttribute'/>"/>
                <div class="d-flex gap-2">
                    <c:choose>
                        <c:when test="${oneIdLinkNeedsOperator}">
                            <a class="btn btn-primary" href="${pageContext.request.contextPath}/oneId/linkConfirm"><fmt:message key="oneid.linkConfirm.checkAgainButton"/></a>
                        </c:when>
                        <c:otherwise>
                            <button type="submit" class="btn btn-primary"><fmt:message key="oneid.linkConfirm.confirmButton"/></button>
                        </c:otherwise>
                    </c:choose>
                    <button type="submit" formaction="${pageContext.request.contextPath}/oneId/linkCancel" class="btn btn-secondary"><fmt:message key="oneid.linkConfirm.cancelButton"/></button>
                </div>
            </form>
        </div>
    </div>
</main>
</body>
</html>
