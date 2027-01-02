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

    Ontario ONE ID Security Audit & Operational Counters Viewer
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.admin.audit.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container-fluid py-4 px-4">
    <h1 class="h4 mb-3"><fmt:message key="oneid.admin.audit.heading"/></h1>

    <div class="row g-3 mb-3">
        <div class="col-md-4">
            <div class="card"><div class="card-body">
                <div class="small text-muted"><fmt:message key="oneid.admin.audit.pendingRevocations"/></div>
                <div class="h5 mb-0"><carlos:encode value="${oneIdPendingRevocations}" context="html"/></div>
            </div></div>
        </div>
        <div class="col-md-4">
            <div class="card"><div class="card-body">
                <div class="small text-muted"><fmt:message key="oneid.admin.audit.exhaustedNotices"/></div>
                <div class="h5 mb-0"><carlos:encode value="${oneIdExhaustedNotifications}" context="html"/></div>
            </div></div>
        </div>
        <div class="col-md-4">
            <div class="card"><div class="card-body">
                <div class="small text-muted"><fmt:message key="oneid.admin.audit.pendingLatches"/></div>
                <div class="h5 mb-0"><carlos:encode value="${oneIdPendingLatchCount}" context="html"/></div>
            </div></div>
        </div>
    </div>

    <form method="get" action="${pageContext.request.contextPath}/admin/oneId/audit" class="row g-2 mb-3">
        <div class="col-md-4">
            <label for="auditAccount" class="form-label small mb-1"><fmt:message key="oneid.admin.audit.filterAccount"/></label>
            <input id="auditAccount" name="securityNo" type="text" class="form-control form-control-sm${oneIdAuditAccountUnknown ? ' is-invalid' : ''}"
                   <c:if test="${oneIdAuditAccountUnknown}">aria-invalid="true" aria-describedby="auditAccountError"</c:if>
                   value="<carlos:encode value='${param.securityNo}' context='htmlAttribute'/>"/>
            <c:if test="${oneIdAuditAccountUnknown}">
                <div id="auditAccountError" class="invalid-feedback"><fmt:message key="oneid.admin.audit.filterAccountUnknown"/></div>
            </c:if>
        </div>
        <div class="col-md-3">
            <label for="auditEventType" class="form-label small mb-1"><fmt:message key="oneid.admin.audit.filterEventType"/></label>
            <input id="auditEventType" name="eventType" type="text" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.eventType}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-3">
            <label for="auditSupportRef" class="form-label small mb-1"><fmt:message key="oneid.admin.audit.filterSupportRef"/></label>
            <input id="auditSupportRef" name="supportRef" type="text" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.supportRef}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-2 d-flex align-items-end">
            <button type="submit" class="btn btn-primary btn-sm w-100"><fmt:message key="oneid.common.filter"/></button>
        </div>
    </form>

    <%-- No list for a login that does not exist: "no events" would sound like an answer about an account. --%>
    <c:if test="${not oneIdAuditAccountUnknown}">
    <div class="table-responsive">
        <table class="table table-sm table-striped bg-white">
            <thead>
                <tr>
                    <th><fmt:message key="oneid.admin.audit.colTimestamp"/></th>
                    <th><fmt:message key="oneid.admin.audit.colEventType"/></th>
                    <th><fmt:message key="oneid.admin.audit.colOutcome"/></th>
                    <th><fmt:message key="oneid.admin.audit.colReason"/></th>
                    <th><fmt:message key="oneid.admin.audit.colAccount"/></th>
                    <th><fmt:message key="oneid.admin.audit.colActor"/></th>
                    <th><fmt:message key="oneid.admin.audit.colDetails"/></th>
                    <th><fmt:message key="oneid.admin.audit.colSupportRef"/></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="row" items="${oneIdAuditRows}">
                    <tr>
                        <td><carlos:encode value="${row.eventTime}" context="html"/></td>
                        <td><carlos:encode value="${row.eventType}" context="html"/></td>
                        <td><carlos:encode value="${row.outcome}" context="html"/></td>
                        <td><carlos:encode value="${row.reasonCode}" context="html"/></td>
                        <td><carlos:encode value="${oneIdAccountNames[row.securityNo]}" context="html"/></td>
                        <td><carlos:encode value="${oneIdAccountNames[row.actorSecurityNo]}" context="html"/></td>
                        <td class="text-break"><carlos:encode value="${row.detailSummary}" context="html"/></td>
                        <td><code><carlos:encode value="${row.supportRef}" context="html"/></code></td>
                    </tr>
                </c:forEach>
                <c:if test="${empty oneIdAuditRows}">
                    <tr>
                        <td colspan="8" class="text-center text-muted py-3"><fmt:message key="oneid.admin.audit.empty"/></td>
                    </tr>
                </c:if>
            </tbody>
        </table>
    </div>

    <nav aria-label="Pagination" class="d-flex justify-content-between align-items-center small text-muted">
        <div>
            <fmt:message key="oneid.admin.gatewayLog.totalLabel"/>:
            <strong><carlos:encode value="${oneIdAuditTotal}" context="html"/></strong>
            (<carlos:encode value="${oneIdAuditPage}" context="html"/> / <carlos:encode value="${oneIdAuditTotalPages}" context="html"/>)
        </div>
        <div class="d-flex gap-2">
            <c:if test="${oneIdAuditPage gt 1}">
                <a class="btn btn-outline-secondary btn-sm"
                   href="${pageContext.request.contextPath}/admin/oneId/audit?page=${carlos:forUriComponent(oneIdAuditPage - 1)}&amp;securityNo=${carlos:forUriComponent(param.securityNo)}&amp;eventType=${carlos:forUriComponent(param.eventType)}&amp;supportRef=${carlos:forUriComponent(param.supportRef)}"><fmt:message key="oneid.admin.gatewayLog.prev"/></a>
            </c:if>
            <c:if test="${oneIdAuditPage lt oneIdAuditTotalPages}">
                <a class="btn btn-outline-secondary btn-sm"
                   href="${pageContext.request.contextPath}/admin/oneId/audit?page=${carlos:forUriComponent(oneIdAuditPage + 1)}&amp;securityNo=${carlos:forUriComponent(param.securityNo)}&amp;eventType=${carlos:forUriComponent(param.eventType)}&amp;supportRef=${carlos:forUriComponent(param.supportRef)}"><fmt:message key="oneid.admin.gatewayLog.next"/></a>
            </c:if>
        </div>
    </nav>
    </c:if>
</main>
</body>
</html>
