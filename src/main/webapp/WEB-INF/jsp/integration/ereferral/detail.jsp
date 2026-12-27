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
    <c:set var="patientName" value="${empty ereferralPatient.name ? '-' : ereferralPatient.name}"/>
    <c:set var="patientDob" value="${empty ereferralPatient.dateOfBirth ? '-' : ereferralPatient.dateOfBirth}"/>
    <c:set var="patientChartNo" value="${empty ereferralPatient.chartNo ? '-' : ereferralPatient.chartNo}"/>
    <p id="ereferralPatient" class="fs-5">
        <strong class="me-3"><carlos:encode value="${patientName}"/></strong>
        <span class="me-3"><fmt:message key="ereferral.col.dob"/>: <carlos:encode value="${patientDob}"/></span>
        <span><fmt:message key="ereferral.col.chartNo"/>: <carlos:encode value="${patientChartNo}"/></span>
    </p>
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
            <c:if test="${ereferralPartnerNotTold}">
                <div id="ereferralPartnerNotTold" class="alert alert-danger" role="alert"><fmt:message key="ereferral.detail.partnerNotTold"/></div>
            </c:if>
        </c:when>
        <c:otherwise>
            <c:if test="${ereferralNeedsToBeSeen}">
                <div class="alert alert-warning" role="status"><fmt:message key="ereferral.detail.needsToBeSeen"/></div>
            </c:if>
            <c:if test="${not empty ereferralCorrection}">
                <section id="ereferralCorrection" class="card border-warning mb-4" aria-labelledby="ereferralCorrectionTitle">
                    <div class="card-body">
                        <h2 id="ereferralCorrectionTitle" class="h5"><fmt:message key="ereferral.correction.title"/></h2>
                        <fmt:message key="ereferral.correction.intro" var="correctionIntro">
                            <fmt:param value="${ereferralCorrection.received}"/>
                        </fmt:message>
                        <p><carlos:encode value="${correctionIntro}"/></p>
                        <c:if test="${not empty ereferralCorrection.newerContent}">
                            <fmt:message key="ereferral.correction.newerContent" var="newerContent">
                                <fmt:param value="${ereferralCorrection.newerContent}"/>
                            </fmt:message>
                            <div id="ereferralCorrectionNewer" class="alert alert-warning" role="alert"><carlos:encode value="${newerContent}"/></div>
                        </c:if>
                        <c:choose>
                            <c:when test="${empty ereferralCorrection.changes}">
                                <p><fmt:message key="ereferral.correction.noChange"/></p>
                            </c:when>
                            <c:otherwise>
                                <div class="table-responsive">
                                    <table class="table table-sm align-top">
                                        <thead>
                                        <tr>
                                            <th scope="col"><fmt:message key="ereferral.correction.item"/></th>
                                            <th scope="col"><fmt:message key="ereferral.correction.current"/></th>
                                            <th scope="col"><fmt:message key="ereferral.correction.proposed"/></th>
                                        </tr>
                                        </thead>
                                        <tbody>
                                        <c:forEach items="${ereferralCorrection.changes}" var="change">
                                            <tr>
                                                <th scope="row">
                                                    <c:choose>
                                                        <c:when test="${empty change.labelKey}"><carlos:encode value="${change.label}"/></c:when>
                                                        <c:otherwise><fmt:message key="${change.labelKey}"/></c:otherwise>
                                                    </c:choose>
                                                </th>
                                                <c:choose>
                                                    <c:when test="${change.labelKey eq 'ereferral.correction.otherParts'}">
                                                        <td colspan="2"><carlos:encode value="${change.proposed}"/></td>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <td style="white-space: pre-line"><c:choose><c:when test="${empty change.current}"><fmt:message key="ereferral.correction.noValue"/></c:when><c:otherwise><carlos:encode value="${change.current}"/></c:otherwise></c:choose></td>
                                                        <td style="white-space: pre-line"><c:choose><c:when test="${empty change.proposed}"><fmt:message key="ereferral.correction.noValue"/></c:when><c:otherwise><carlos:encode value="${change.proposed}"/></c:otherwise></c:choose></td>
                                                    </c:otherwise>
                                                </c:choose>
                                            </tr>
                                        </c:forEach>
                                        </tbody>
                                    </table>
                                </div>
                            </c:otherwise>
                        </c:choose>
                        <c:if test="${ereferralCanWrite}">
                            <form method="post" action="<c:url value='/ereferral/reconcileCorrection'/>" class="d-flex gap-2">
                                <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                                <input type="hidden" name="correctionReceived" value="${carlos:forHtmlAttribute(ereferralRequest.pendingCorrectionAt)}">
                                <input type="hidden" name="contentApplied" value="${carlos:forHtmlAttribute(ereferralRequest.contentAppliedAt)}">
                                <button type="submit" name="decision" value="accept" class="btn btn-primary btn-sm">
                                    <fmt:message key="ereferral.btn.acceptCorrection"/>
                                </button>
                                <button type="submit" name="decision" value="keep" class="btn btn-outline-secondary btn-sm">
                                    <fmt:message key="ereferral.btn.keepCurrent"/>
                                </button>
                            </form>
                        </c:if>
                    </div>
                </section>
            </c:if>
            <c:url var="pdfUrl" value="/ereferral/printPacket">
                <c:param name="serviceRequestId" value="${ereferralRequest.fhirServiceRequestId}"/>
            </c:url>
            <div class="mb-4">
                <a class="btn btn-outline-primary btn-sm" href="${carlos:forHtmlAttribute(pdfUrl)}">
                    <fmt:message key="ereferral.btn.printPacket"/>
                </a>
            </div>

            <dl class="row">
                <dt class="col-sm-3"><fmt:message key="ereferral.detail.reason"/></dt>
                <dd class="col-sm-9">
                    <c:forEach items="${ereferralClinicalDetails.reasons}" var="reason">
                        <p class="mb-1" style="white-space: pre-line"><carlos:encode value="${reason}"/></p>
                    </c:forEach>
                    <c:if test="${empty ereferralClinicalDetails.reasons}"><fmt:message key="${empty ereferralFormAnswers ? 'ereferral.detail.noReason' : 'ereferral.detail.reasonInForm'}"/></c:if>
                </dd>
                <c:if test="${not empty ereferralClinicalDetails.service}">
                    <dt class="col-sm-3"><fmt:message key="ereferral.detail.requestedService"/></dt>
                    <dd class="col-sm-9"><carlos:encode value="${ereferralClinicalDetails.service}"/></dd>
                </c:if>
                <c:if test="${not empty ereferralClinicalDetails.priority}">
                    <dt class="col-sm-3"><fmt:message key="ereferral.detail.priority"/></dt>
                    <dd class="col-sm-9"><carlos:encode value="${ereferralClinicalDetails.priority}"/></dd>
                </c:if>
                <c:if test="${not empty ereferralClinicalDetails.notes}">
                    <dt class="col-sm-3"><fmt:message key="ereferral.detail.notes"/></dt>
                    <dd class="col-sm-9">
                        <c:forEach items="${ereferralClinicalDetails.notes}" var="note">
                            <p class="mb-1" style="white-space: pre-line"><carlos:encode value="${note}"/></p>
                        </c:forEach>
                    </dd>
                </c:if>
            </dl>

            <c:if test="${ereferralFormUnreadable}">
                <div class="alert alert-warning" role="status"><fmt:message key="ereferral.detail.formUnreadable"/></div>
            </c:if>
            <c:if test="${not empty ereferralFormAnswers}">
                <h2 class="h5"><fmt:message key="ereferral.detail.formAnswers"/></h2>
                <c:forEach items="${ereferralFormAnswers}" var="formAnswers">
                    <dl class="row border rounded bg-white mx-0 mb-3 py-2">
                        <c:forEach items="${formAnswers}" var="row">
                            <dt class="col-sm-3"><carlos:encode value="${row.questionText()}"/></dt>
                            <dd class="col-sm-9">
                                <c:forEach items="${row.answers()}" var="answer">
                                    <p class="mb-1" style="white-space: pre-line"><carlos:encode value="${answer}"/></p>
                                </c:forEach>
                                <c:if test="${row.incomplete()}">
                                    <p class="alert alert-warning py-1 px-2 mb-1"><fmt:message key="ereferral.detail.answerNotShown"/></p>
                                </c:if>
                            </dd>
                        </c:forEach>
                    </dl>
                </c:forEach>
            </c:if>

            <c:if test="${not empty ereferralClinicalDetails.appointments}">
                <h2 class="h5"><fmt:message key="ereferral.detail.appointments"/></h2>
                <c:forEach items="${ereferralClinicalDetails.appointments}" var="appointment">
                    <dl class="row border rounded bg-white mx-0 mb-2 py-2">
                        <dt class="col-sm-3">
                            <c:choose>
                                <c:when test="${not empty appointment.when()}"><carlos:encode value="${appointment.when()}"/></c:when>
                                <c:otherwise><fmt:message key="ereferral.detail.appointmentNoTime"/></c:otherwise>
                            </c:choose>
                        </dt>
                        <dd class="col-sm-9"><carlos:encode value="${appointment.status}"/></dd>
                        <c:if test="${not empty appointment.description}">
                            <dt class="col-sm-3"><fmt:message key="ereferral.detail.appointmentDescription"/></dt>
                            <dd class="col-sm-9"><carlos:encode value="${appointment.description}"/></dd>
                        </c:if>
                        <c:if test="${not empty appointment.place}">
                            <dt class="col-sm-3"><fmt:message key="ereferral.detail.appointmentPlace"/></dt>
                            <dd class="col-sm-9"><carlos:encode value="${appointment.place}"/></dd>
                        </c:if>
                        <c:if test="${not empty appointment.instructions}">
                            <dt class="col-sm-3"><fmt:message key="ereferral.detail.appointmentInstructions"/></dt>
                            <dd class="col-sm-9" style="white-space: pre-line"><carlos:encode value="${appointment.instructions}"/></dd>
                        </c:if>
                        <c:if test="${not empty appointment.comment}">
                            <dt class="col-sm-3"><fmt:message key="ereferral.detail.appointmentComment"/></dt>
                            <dd class="col-sm-9" style="white-space: pre-line"><carlos:encode value="${appointment.comment}"/></dd>
                        </c:if>
                    </dl>
                </c:forEach>
            </c:if>

            <h2 class="h5"><fmt:message key="ereferral.detail.communications"/></h2>
            <c:forEach items="${ereferralCommunications}" var="comm">
                <div class="card mb-2">
                    <div class="card-body py-2">
                        <small class="text-muted"><carlos:encode value="${comm.senderRole}"/></small>
                        <c:set var="deliveryState" value="${ereferralDeliveryStates[comm.fhirCommunicationId]}"/>
                        <c:if test="${not empty deliveryState}">
                            <span class="badge ${deliveryState eq 'ereferral.delivery.sent' ? 'text-bg-success' : deliveryState eq 'ereferral.delivery.queued' ? 'text-bg-secondary' : 'text-bg-danger'}"><fmt:message key="${deliveryState}"/></span>
                        </c:if>
                        <p class="mb-0"><carlos:encode value="${comm.messageText}"/></p>
                        <c:forEach items="${ereferralEarlierTexts[comm.fhirCommunicationId]}" var="earlier">
                            <fmt:message key="ereferral.detail.earlierText" var="earlierLabel">
                                <fmt:param value="${earlier.when()}"/>
                            </fmt:message>
                            <p class="mb-0 small text-muted" style="white-space: pre-line"><carlos:encode value="${earlierLabel}"/> <carlos:encode value="${earlier.text}"/></p>
                        </c:forEach>
                    </div>
                </div>
            </c:forEach>

            <c:if test="${ereferralCanSend}">
                <form method="post" action="<c:url value='/ereferral/sendMessage'/>" class="mt-3 mb-4">
                    <input type="hidden" name="serviceRequestId" value="${carlos:forHtmlAttribute(ereferralRequest.fhirServiceRequestId)}">
                    <c:if test="${not ereferralMessagesDelivered}">
                        <p id="ereferralNotDelivered" class="alert alert-warning"><fmt:message key="ereferral.message.notDelivered"/></p>
                    </c:if>
                    <div class="mb-2">
                        <label for="ereferralMessageText" class="form-label"><fmt:message key="ereferral.label.newMessage"/></label>
                        <textarea id="ereferralMessageText" name="messageText" class="form-control" rows="3" maxlength="8192" required<c:if test="${not ereferralMessagesDelivered}"> aria-describedby="ereferralNotDelivered"</c:if>></textarea>
                    </div>
                    <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="${ereferralMessagesDelivered ? 'ereferral.btn.sendMessage' : 'ereferral.btn.saveMessage'}"/></button>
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
                    <c:choose>
                        <c:when test="${not empty ereferralPatient.name}">
                            <fmt:message key="ereferral.confirm.revokePatient" var="confirmRevokeMsg">
                                <fmt:param value="${patientName}"/>
                                <fmt:param value="${patientDob}"/>
                                <fmt:param value="${patientChartNo}"/>
                            </fmt:message>
                        </c:when>
                        <c:otherwise>
                            <fmt:message key="ereferral.confirm.revoke" var="confirmRevokeMsg"/>
                        </c:otherwise>
                    </c:choose>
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
