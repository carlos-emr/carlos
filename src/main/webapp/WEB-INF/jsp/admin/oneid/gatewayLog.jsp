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

    Ontario ONE Access Provider Gateway Transaction Log Viewer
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
    <title><fmt:message key="oneid.admin.gatewayLog.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container-fluid py-4 px-4">
    <h1 class="h4 mb-2"><fmt:message key="oneid.admin.gatewayLog.heading"/></h1>
    <p class="text-muted small mb-3"><fmt:message key="oneid.admin.gatewayLog.subtitle"/></p>

    <c:if test="${not empty oneIdGatewayFilterErrors}">
        <div class="alert alert-danger" role="alert"><fmt:message key="oneid.admin.gatewayLog.filterErrors"/></div>
    </c:if>

    <form method="get" action="${pageContext.request.contextPath}/admin/oneId/gatewayLog" class="row g-2 mb-3">
        <div class="col-md-2">
            <label for="gwFromDate" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.fromDate"/></label>
            <input id="gwFromDate" name="fromDate" type="date" class="form-control form-control-sm${empty oneIdGatewayFilterErrors.fromDate ? '' : ' is-invalid'}"
                   <c:if test="${not empty oneIdGatewayFilterErrors.fromDate}">aria-invalid="true" aria-describedby="gwFromDateError"</c:if>
                   value="<carlos:encode value='${not empty oneIdFromDate ? oneIdFromDate : param.fromDate}' context='htmlAttribute'/>"/>
            <c:if test="${not empty oneIdGatewayFilterErrors.fromDate}">
                <div id="gwFromDateError" class="invalid-feedback"><fmt:message key="${oneIdGatewayFilterErrors.fromDate}"/></div>
            </c:if>
        </div>
        <div class="col-md-2">
            <label for="gwToDate" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.toDate"/></label>
            <input id="gwToDate" name="toDate" type="date" class="form-control form-control-sm${empty oneIdGatewayFilterErrors.toDate ? '' : ' is-invalid'}"
                   <c:if test="${not empty oneIdGatewayFilterErrors.toDate}">aria-invalid="true" aria-describedby="gwToDateError"</c:if>
                   value="<carlos:encode value='${not empty oneIdToDate ? oneIdToDate : param.toDate}' context='htmlAttribute'/>"/>
            <c:if test="${not empty oneIdGatewayFilterErrors.toDate}">
                <div id="gwToDateError" class="invalid-feedback"><fmt:message key="${oneIdGatewayFilterErrors.toDate}"/></div>
            </c:if>
        </div>
        <div class="col-md-2">
            <label for="gwServiceCode" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.serviceCode"/></label>
            <input id="gwServiceCode" name="serviceCode" type="text" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.serviceCode}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-2">
            <label for="gwOutcome" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.outcome"/></label>
            <input id="gwOutcome" name="outcomeCategory" type="text" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.outcomeCategory}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-2">
            <label for="gwProviderNo" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.providerNo"/></label>
            <input id="gwProviderNo" name="providerNo" type="text" maxlength="6" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.providerNo}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-2">
            <label for="gwDemographicNo" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.demographicNo"/></label>
            <input id="gwDemographicNo" name="demographicNo" type="number" min="1" class="form-control form-control-sm${empty oneIdGatewayFilterErrors.demographicNo ? '' : ' is-invalid'}"
                   <c:if test="${not empty oneIdGatewayFilterErrors.demographicNo}">aria-invalid="true" aria-describedby="gwDemographicNoError"</c:if>
                   value="<carlos:encode value='${param.demographicNo}' context='htmlAttribute'/>"/>
            <c:if test="${not empty oneIdGatewayFilterErrors.demographicNo}">
                <div id="gwDemographicNoError" class="invalid-feedback"><fmt:message key="${oneIdGatewayFilterErrors.demographicNo}"/></div>
            </c:if>
        </div>
        <div class="col-md-4">
            <label for="gwRef" class="form-label small mb-1"><fmt:message key="oneid.admin.gatewayLog.requestOrSupportRef"/></label>
            <input id="gwRef" name="ref" type="text" class="form-control form-control-sm"
                   value="<carlos:encode value='${param.ref}' context='htmlAttribute'/>"/>
        </div>
        <div class="col-md-2 d-flex align-items-end">
            <button type="submit" class="btn btn-primary btn-sm w-100"><fmt:message key="oneid.common.filter"/></button>
        </div>
    </form>

    <%-- No list after a filter that could not be read: "no matches" would be untrue. --%>
    <c:if test="${empty oneIdGatewayFilterErrors}">
    <div class="table-responsive">
        <table class="table table-sm table-striped bg-white">
            <thead>
                <tr>
                    <th><fmt:message key="oneid.admin.gatewayLog.colStarted"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.providerNo"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.demographicNo"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colService"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colMethodPath"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colStatus"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colOutcome"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colDuration"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colXRequestId"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colXGtwyTxId"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colXLobTxId"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colFhirIssue"/></th>
                    <th><fmt:message key="oneid.admin.gatewayLog.colSupportRef"/></th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="row" items="${oneIdGatewayRows}">
                    <tr>
                        <td><carlos:encode value="${row.startedAt}" context="html"/></td>
                        <td><carlos:encode value="${row.initiatingProviderNo}" context="html"/></td>
                        <td><carlos:encode value="${row.demographicNo}" context="html"/></td>
                        <td><carlos:encode value="${row.serviceCode}" context="html"/></td>
                        <td><code><carlos:encode value="${row.httpMethod}" context="html"/> <carlos:encode value="${row.endpointPath}" context="html"/></code></td>
                        <td><carlos:encode value="${row.httpStatus}" context="html"/></td>
                        <td><carlos:encode value="${row.outcomeCategory}" context="html"/></td>
                        <td><carlos:encode value="${row.durationMs}" context="html"/></td>
                        <td><code><carlos:encode value="${row.XRequestId}" context="html"/></code></td>
                        <td><code><carlos:encode value="${row.XGtwyTxId}" context="html"/></code></td>
                        <td><code><carlos:encode value="${row.XLobTxId}" context="html"/></code></td>
                        <td><carlos:encode value="${row.fhirIssueCode}" context="html"/></td>
                        <td><code><carlos:encode value="${row.supportRef}" context="html"/></code></td>
                    </tr>
                </c:forEach>
                <c:if test="${empty oneIdGatewayRows}">
                    <tr>
                        <td colspan="13" class="text-center text-muted py-3">
                            <fmt:message key="oneid.admin.gatewayLog.empty"/>
                        </td>
                    </tr>
                </c:if>
            </tbody>
        </table>
    </div>

    <nav aria-label="Pagination" class="d-flex justify-content-between align-items-center small text-muted">
        <div>
            <fmt:message key="oneid.admin.gatewayLog.totalLabel"/>:
            <strong><carlos:encode value="${oneIdGatewayTotal}" context="html"/></strong>
            (<carlos:encode value="${oneIdGatewayPage}" context="html"/> / <carlos:encode value="${oneIdGatewayTotalPages}" context="html"/>)
        </div>
        <div class="d-flex gap-2">
            <c:if test="${oneIdGatewayPage gt 1}">
                <a class="btn btn-outline-secondary btn-sm"
                   href="${pageContext.request.contextPath}/admin/oneId/gatewayLog?page=${carlos:forUriComponent(oneIdGatewayPage - 1)}&amp;fromDate=<carlos:encode value='${not empty oneIdFromDate ? oneIdFromDate : param.fromDate}' context='uriComponent'/>&amp;toDate=<carlos:encode value='${not empty oneIdToDate ? oneIdToDate : param.toDate}' context='uriComponent'/>&amp;serviceCode=<carlos:encode value='${param.serviceCode}' context='uriComponent'/>&amp;outcomeCategory=<carlos:encode value='${param.outcomeCategory}' context='uriComponent'/>&amp;providerNo=<carlos:encode value='${param.providerNo}' context='uriComponent'/>&amp;demographicNo=<carlos:encode value='${param.demographicNo}' context='uriComponent'/>&amp;ref=<carlos:encode value='${param.ref}' context='uriComponent'/>">
                    <fmt:message key="oneid.admin.gatewayLog.prev"/>
                </a>
            </c:if>
            <c:if test="${oneIdGatewayPage lt oneIdGatewayTotalPages}">
                <a class="btn btn-outline-secondary btn-sm"
                   href="${pageContext.request.contextPath}/admin/oneId/gatewayLog?page=${carlos:forUriComponent(oneIdGatewayPage + 1)}&amp;fromDate=<carlos:encode value='${not empty oneIdFromDate ? oneIdFromDate : param.fromDate}' context='uriComponent'/>&amp;toDate=<carlos:encode value='${not empty oneIdToDate ? oneIdToDate : param.toDate}' context='uriComponent'/>&amp;serviceCode=<carlos:encode value='${param.serviceCode}' context='uriComponent'/>&amp;outcomeCategory=<carlos:encode value='${param.outcomeCategory}' context='uriComponent'/>&amp;providerNo=<carlos:encode value='${param.providerNo}' context='uriComponent'/>&amp;demographicNo=<carlos:encode value='${param.demographicNo}' context='uriComponent'/>&amp;ref=<carlos:encode value='${param.ref}' context='uriComponent'/>">
                    <fmt:message key="oneid.admin.gatewayLog.next"/>
                </a>
            </c:if>
        </div>
    </nav>
    </c:if>
</main>
</body>
</html>
