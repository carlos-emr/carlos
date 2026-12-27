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
<%@ page contentType="text/html; charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setLocale value="${ereferralLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(ereferralLocale.language)}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="ereferral.detail.title"/></title>
    <link rel="stylesheet" href="<c:url value='/library/bootstrap/5.3.8/css/bootstrap.min.css'/>">
    <script src="<c:url value='/csrfguard'/>"></script>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h3 mb-3"><fmt:message key="ereferral.detail.title"/></h1>
    <dl class="row">
        <dt class="col-sm-3"><fmt:message key="ereferral.col.requestId"/></dt>
        <dd class="col-sm-9"><carlos:encode value="${ereferralRequest.fhirServiceRequestId}"/></dd>
        <dt class="col-sm-3"><fmt:message key="ereferral.col.workflow"/></dt>
        <dd class="col-sm-9"><carlos:encode value="${ereferralRequest.workflowKind}"/></dd>
        <dt class="col-sm-3"><fmt:message key="ereferral.col.status"/></dt>
        <dd class="col-sm-9"><carlos:encode value="${ereferralRequest.status}"/></dd>
        <dt class="col-sm-3"><fmt:message key="ereferral.col.taskStatus"/></dt>
        <dd class="col-sm-9"><carlos:encode value="${ereferralRequest.taskStatus}"/></dd>
    </dl>

    <c:choose>
        <c:when test="${ereferralRequest.revoked}">
            <div class="alert alert-secondary" role="status">
                <fmt:message key="ereferral.detail.revokedNotice"/>
            </div>
        </c:when>
        <c:otherwise>
            <c:url var="pdfUrl" value="/ereferral/printPacket">
                <c:param name="serviceRequestId" value="${ereferralRequest.fhirServiceRequestId}"/>
            </c:url>
            <div class="mb-4">
                <a class="btn btn-outline-primary btn-sm" href="${carlos:forHtmlAttribute(pdfUrl)}">
                    <fmt:message key="ereferral.btn.printPacket"/>
                </a>
            </div>

            <h2 class="h5"><fmt:message key="ereferral.detail.communications"/></h2>
            <c:forEach items="${ereferralCommunications}" var="comm">
                <div class="card mb-2">
                    <div class="card-body py-2">
                        <small class="text-muted"><carlos:encode value="${comm.senderRole}"/></small>
                        <p class="mb-0"><carlos:encode value="${comm.messageText}"/></p>
                    </div>
                </div>
            </c:forEach>

            <c:if test="${ereferralCanSend}">
                <form method="post" action="<c:url value='/ereferral/sendMessage'/>" class="mt-3 mb-4">
                    <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                    <div class="mb-2">
                        <label for="ereferralMessageText" class="form-label"><fmt:message key="ereferral.label.newMessage"/></label>
                        <textarea id="ereferralMessageText" name="messageText" class="form-control" rows="3" maxlength="8192" required></textarea>
                    </div>
                    <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="ereferral.btn.sendMessage"/></button>
                </form>
            </c:if>

            <c:if test="${ereferralCanWrite}">
                <c:if test="${ereferralCanReconcile}">
                    <div class="alert alert-info" id="correction-review">
                        <fmt:message key="ereferral.detail.correctionReview"/>
                        <div><fmt:message key="ereferral.admin.deadLetter.headerId"/>
                            <strong><carlos:encode value="${ereferralCorrectionMessageId}"/></strong>
                        </div>
                    </div>
                </c:if>
                <div class="d-flex gap-2">
                    <c:if test="${ereferralCanConvert}">
                        <form method="post" action="<c:url value='/ereferral/convertToReferral'/>">
                            <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                            <button type="submit" class="btn btn-outline-secondary btn-sm">
                                <fmt:message key="ereferral.btn.convertToReferral"/>
                            </button>
                        </form>
                    </c:if>
                    <c:if test="${ereferralCanReconcile}">
                        <form method="post" action="<c:url value='/ereferral/reconcileCorrection'/>">
                            <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                            <input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(ereferralCorrectionVersion)}">
                            <button type="submit" class="btn btn-outline-info btn-sm" aria-describedby="correction-review">
                                <fmt:message key="ereferral.btn.reconcileCorrection"/>
                            </button>
                        </form>
                    </c:if>
                    <fmt:message key="ereferral.confirm.revoke" var="confirmRevokeMsg"/>
                    <form method="post" action="<c:url value='/ereferral/revokeRequest'/>"
                          data-confirm-action="revoke"
                          data-confirm-message="${carlos:forHtmlAttribute(confirmRevokeMsg)}">
                        <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                        <button type="submit" class="btn btn-outline-danger btn-sm">
                            <fmt:message key="ereferral.btn.revokeRequest"/>
                        </button>
                    </form>
                </div>
            </c:if>
        </c:otherwise>
    </c:choose>
</main>
<script src="<c:url value='/js/integration/ereferral-ui.js'/>"></script>
</body>
</html>
