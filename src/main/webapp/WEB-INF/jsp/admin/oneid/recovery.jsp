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

    Ontario ONE ID Emergency Recovery & Bulk Reconciliation Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" import="java.util.Date" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.admin.recovery.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h4 mb-3"><fmt:message key="oneid.admin.recovery.heading"/></h1>

    <c:if test="${oneIdRecoverySuccess eq true}">
        <div class="alert alert-success" role="status">
            <fmt:message key="oneid.admin.recovery.completedSuccess"/>
            <c:if test="${not empty oneIdReconcileSummary}">
                <fmt:message key="oneid.admin.recovery.reconcileCounts">
                    <fmt:param value="${oneIdReconcileSummary.disabledSwitches}"/>
                    <fmt:param value="${oneIdReconcileSummary.revokedLinks}"/>
                    <fmt:param value="${oneIdReconcileSummary.clearedTokens}"/>
                </fmt:message>
            </c:if>
            <c:if test="${not empty oneIdSupportRef}">
                (<code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>)
            </c:if>
        </div>
    </c:if>
    <c:if test="${oneIdLinkRequestConfirmed eq true}">
        <div class="alert alert-success" role="status">
            <fmt:message key="oneid.admin.recovery.linkRequest.confirmedSuccess"/>
            (<code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>)
        </div>
    </c:if>
    <c:if test="${oneIdNoticeQueued eq true}">
        <div class="alert alert-success" role="status">
            <fmt:message key="oneid.admin.recovery.notices.queuedSuccess"/>
            (<code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>)
        </div>
    </c:if>
    <c:if test="${not empty oneIdRecoveryErrorKey}">
        <div class="alert alert-danger" role="alert"><fmt:message key="${oneIdRecoveryErrorKey}"/></div>
    </c:if>
    <c:if test="${not empty oneIdRecoveryError}">
        <div class="alert alert-danger" role="alert">
            <carlos:encode value="${oneIdRecoveryError}" context="html"/>
        </div>
    </c:if>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.recovery.linkRequest.heading"/></div>
        <div class="card-body">
            <p class="small text-muted"><fmt:message key="oneid.admin.recovery.linkRequest.instructions"/></p>
            <c:if test="${empty oneIdWaitingLinks}">
                <p class="mb-0"><fmt:message key="${oneIdWaitingLinksUnreadable ? 'oneid.admin.recovery.linkRequest.unreadable' : 'oneid.admin.recovery.linkRequest.none'}"/></p>
            </c:if>
            <c:forEach items="${oneIdWaitingLinks}" var="waiting">
                <div class="border-top pt-3 mt-3">
                    <dl class="row mb-2">
                        <dt class="col-sm-3"><fmt:message key="oneid.admin.recovery.linkRequest.personLabel"/></dt>
                        <dd class="col-sm-9">
                            <carlos:encode value="${waiting.providerName}" context="html"/>
                            (<carlos:encode value="${waiting.userName}" context="html"/>)
                        </dd>
                        <c:if test="${not empty waiting.upstreamIdp}">
                            <dt class="col-sm-3"><fmt:message key="oneid.linkConfirm.upstreamIdpLabel"/></dt>
                            <dd class="col-sm-9"><carlos:encode value="${waiting.upstreamIdp}" context="html"/></dd>
                        </c:if>
                        <dt class="col-sm-3"><fmt:message key="oneid.linkConfirm.endsAtLabel"/></dt>
                        <dd class="col-sm-9"><fmt:formatDate value="${waiting.endsAt}" type="time" timeStyle="short"/></dd>
                    </dl>
                    <c:choose>
                        <c:when test="${waiting.confirmed}">
                            <p class="text-success mb-0"><fmt:message key="oneid.admin.recovery.linkRequest.confirmed"/></p>
                        </c:when>
                        <c:otherwise>
                            <c:set var="waitingId"><carlos:encode value="${waiting.attemptId}" context="htmlAttribute"/></c:set>
                            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery" autocomplete="off">
                                <input type="hidden" name="operation" value="confirmLink"/>
                                <input type="hidden" name="attemptId" value="${waitingId}"/>
                                <div class="row g-3">
                                    <div class="col-md-4">
                                        <label class="form-label" for="checkCode${waitingId}"><fmt:message key="oneid.linkConfirm.checkCodeLabel"/></label>
                                        <input id="checkCode${waitingId}" name="checkCode" type="text" maxlength="16" class="form-control" required/>
                                    </div>
                                    <div class="col-md-8">
                                        <label class="form-label" for="notificationEmail${waitingId}"><fmt:message key="oneid.admin.recovery.linkRequest.addressLabel"/></label>
                                        <input id="notificationEmail${waitingId}" name="notificationEmail" type="email" maxlength="255" class="form-control" required
                                               aria-describedby="notificationEmailHelp${waitingId}"
                                               value="<carlos:encode value='${waiting.notificationEmail}' context='htmlAttribute'/>"/>
                                        <div id="notificationEmailHelp${waitingId}" class="form-text"><fmt:message key="oneid.admin.recovery.linkRequest.addressHelp"/></div>
                                    </div>
                                </div>
                                <div class="form-check mt-3">
                                    <input id="ownOneIdSeen${waitingId}" name="ownOneIdSeen" type="checkbox" value="true" class="form-check-input" required/>
                                    <label class="form-check-label" for="ownOneIdSeen${waitingId}"><fmt:message key="oneid.admin.recovery.linkRequest.ownOneIdLabel"/></label>
                                </div>
                                <button type="submit" class="btn btn-primary btn-sm mt-3"><fmt:message key="oneid.admin.recovery.linkRequest.confirmButton"/></button>
                            </form>
                        </c:otherwise>
                    </c:choose>
                </div>
            </c:forEach>
        </div>
    </div>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.recovery.emergencyUnlinkHeading"/></div>
        <div class="card-body">
            <c:if test="${empty oneIdActiveLinks}">
                <p class="mb-0"><fmt:message key="oneid.admin.recovery.links.none"/></p>
            </c:if>
            <c:if test="${not empty oneIdActiveLinks}">
                <div class="table-responsive">
                    <table class="table table-sm align-middle mb-0">
                        <thead>
                            <tr>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.links.accountLabel"/></th>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.links.linkedLabel"/></th>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.reasonLabel"/></th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${oneIdActiveLinks}" var="link">
                                <c:set var="linkedNo"><carlos:encode value="${link.securityNo}" context="htmlAttribute"/></c:set>
                                <tr>
                                    <td id="linkedAccount${linkedNo}"><carlos:encode value="${oneIdAccountNames[link.securityNo]}" context="html"/></td>
                                    <td><fmt:formatDate value="${Date.from(link.linkedAt)}" dateStyle="medium"/></td>
                                    <td>
                                        <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery" class="d-flex gap-2">
                                            <input type="hidden" name="operation" value="emergencyUnlink"/>
                                            <input type="hidden" name="targetSecurityNo" value="${linkedNo}"/>
                                            <label class="visually-hidden" for="unlinkReason${linkedNo}"><fmt:message key="oneid.admin.recovery.reasonLabel"/></label>
                                            <%-- No reason is chosen in advance, so that one click alone removes no link. --%>
                                            <select id="unlinkReason${linkedNo}" name="reason" class="form-select form-select-sm" required>
                                                <option value=""><fmt:message key="oneid.admin.recovery.links.chooseReason"/></option>
                                                <option value="CREDENTIAL_LOST"><fmt:message key="oneid.admin.recovery.reason.credentialLost"/></option>
                                                <option value="ACCOUNT_COMPROMISE"><fmt:message key="oneid.admin.recovery.reason.accountCompromise"/></option>
                                                <option value="STAFF_DEPARTURE"><fmt:message key="oneid.admin.recovery.reason.staffDeparture"/></option>
                                                <option value="ADMIN_RECOVERY"><fmt:message key="oneid.admin.recovery.reason.adminRecovery"/></option>
                                            </select>
                                            <button type="submit" class="btn btn-danger btn-sm text-nowrap" aria-describedby="linkedAccount${linkedNo}"><fmt:message key="oneid.admin.recovery.emergencyUnlinkButton"/></button>
                                        </form>
                                    </td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </div>
            </c:if>
        </div>
    </div>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.recovery.notices.heading"/></div>
        <div class="card-body">
            <p class="small text-muted"><fmt:message key="oneid.admin.recovery.notices.instructions"/></p>
            <c:if test="${empty oneIdUnsentNotices}">
                <p class="mb-0"><fmt:message key="${oneIdUnsentNoticesUnreadable ? 'oneid.admin.recovery.notices.unreadable' : 'oneid.admin.recovery.notices.none'}"/></p>
            </c:if>
            <c:if test="${not empty oneIdUnsentNotices}">
                <div class="table-responsive">
                    <table class="table table-sm align-middle mb-0">
                        <thead>
                            <tr>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.notices.accountLabel"/></th>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.notices.noticeLabel"/></th>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.notices.createdLabel"/></th>
                                <th scope="col"><fmt:message key="oneid.admin.recovery.notices.lastTriedLabel"/></th>
                                <th scope="col"><span class="visually-hidden"><fmt:message key="oneid.admin.recovery.notices.sendButton"/></span></th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${oneIdUnsentNotices}" var="notice">
                                <tr>
                                    <td><carlos:encode value="${notice.securityNo}" context="html"/></td>
                                    <td><fmt:message key="${notice.eventType eq 'ACCOUNT_LINKED' ? 'oneid.admin.recovery.notices.linked' : 'oneid.admin.recovery.notices.unlinked'}"/></td>
                                    <td><fmt:formatDate value="${notice.createdAt}" type="both" dateStyle="medium" timeStyle="short"/></td>
                                    <td><fmt:formatDate value="${notice.lastTriedAt}" type="both" dateStyle="medium" timeStyle="short"/></td>
                                    <td class="text-end">
                                        <c:if test="${notice.unconfirmed}">
                                            <strong class="d-block text-warning-emphasis"><fmt:message key="oneid.admin.recovery.notices.unconfirmed"/></strong>
                                        </c:if>
                                        <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery">
                                            <input type="hidden" name="operation" value="retryNotification"/>
                                            <input type="hidden" name="outboxId" value="<carlos:encode value='${notice.outboxId}' context='htmlAttribute'/>"/>
                                            <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="oneid.admin.recovery.notices.sendButton"/></button>
                                        </form>
                                    </td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </div>
            </c:if>
        </div>
    </div>

    <div class="card">
        <div class="card-header text-danger"><fmt:message key="oneid.admin.recovery.bulkReconcileHeading"/></div>
        <div class="card-body">
            <p class="small text-muted"><fmt:message key="oneid.admin.recovery.bulkReconcileNotice"/></p>
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery">
                <input type="hidden" name="operation" value="disableAndReconcile"/>
                <div class="mb-3">
                    <label class="form-label" for="reconcileReason"><fmt:message key="oneid.admin.recovery.reasonLabel"/></label>
                    <select id="reconcileReason" name="reason" class="form-select" required>
                        <option value="POST_CDS_RECONCILE"><fmt:message key="oneid.admin.recovery.reason.postCdsReconcile"/></option>
                        <option value="ACCOUNT_COMPROMISE"><fmt:message key="oneid.admin.recovery.reason.accountCompromise"/></option>
                        <option value="ADMIN_RECOVERY"><fmt:message key="oneid.admin.recovery.reason.adminRecovery"/></option>
                    </select>
                </div>
                <button type="submit" class="btn btn-warning btn-sm"><fmt:message key="oneid.admin.recovery.bulkReconcileButton"/></button>
            </form>
        </div>
    </div>
</main>
</body>
</html>
