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

    Purpose:
    Administration > Ontario OLIS > Transaction Log.
    Displays PHI-free operational audit entries from olis_transaction_log.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="logUrl" value="${ctx}/admin/olis/transactionLog"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="olis.transactionLog.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/share/css/olis.css"/>
</head>
<body class="bg-light">
<main class="container-fluid py-3">
    <h1 class="h4 mb-1">
        <i class="fa-solid fa-list-check me-2" aria-hidden="true"></i>
        <fmt:message key="olis.transactionLog.heading"/>
    </h1>
    <p class="small text-body-secondary mb-3"><fmt:message key="olis.transactionLog.intro"/></p>

    <section class="card mb-3">
        <div class="card-body">
            <form method="get" action="${carlos:forHtmlAttribute(logUrl)}" class="row g-2 align-items-end" autocomplete="off">
                <div class="col-md-2">
                    <label for="olisTxDemographicNo" class="form-label small mb-1"><fmt:message key="olis.transactionLog.filter.demographicNo"/></label>
                    <input id="olisTxDemographicNo" name="demographicNo" type="text"
                           class="form-control form-control-sm${olisDemoFilterInvalid ? ' is-invalid' : ''}"
                           value="${carlos:forHtmlAttribute(olisDemoFilter)}"
                           aria-invalid="${olisDemoFilterInvalid ? 'true' : 'false'}"<c:if test="${olisDemoFilterInvalid}"> aria-describedby="olisTxDemographicNoError"</c:if>/>
                    <c:if test="${olisDemoFilterInvalid}">
                        <div id="olisTxDemographicNoError" class="invalid-feedback" role="alert"><fmt:message key="ereferral.admin.audit.error.patient"/></div>
                    </c:if>
                </div>
                <div class="col-md-2">
                    <label for="olisTxLimit" class="form-label small mb-1"><fmt:message key="olis.transactionLog.filter.limit"/></label>
                    <input id="olisTxLimit" name="limit" type="number" min="1" max="500" class="form-control form-control-sm"
                           value="${carlos:forHtmlAttribute(olisLimit)}"/>
                </div>
                <div class="col-md-4">
                    <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="olis.transactionLog.btn.filter"/></button>
                    <a class="btn btn-outline-secondary btn-sm" href="${carlos:forHtmlAttribute(logUrl)}"><fmt:message key="olis.transactionLog.btn.clear"/></a>
                </div>
            </form>
        </div>
    </section>

    <section class="card">
        <div class="table-responsive">
            <table id="olisTxTable" class="table table-sm table-hover align-middle mb-0 small">
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.createdAt"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.providerNo"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.requestingPractitioner"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.demographicNo"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.transport"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.profile"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.outcome"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.httpStatus"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.consentBlock"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.results"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.durationMs"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.requestId"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.olisTransactionId"/></th>
                    <th scope="col"><fmt:message key="olis.transactionLog.col.errorCategory"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="tx" items="${olisTransactions}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${tx.createdAt}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.providerNo}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.requestingPractitioner}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.demographicNo}"/></td>
                        <td><carlos:encode value="${tx.transport}"/></td>
                        <td><carlos:encode value="${tx.queryProfile}"/></td>
                        <td><carlos:encode value="${tx.outcome}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.httpStatus}"/></td>
                        <td><carlos:encode value="${tx.consentBlockCode}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.resultCount}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.durationMs}"/></td>
                        <td class="font-monospace"><carlos:encode value="${tx.XRequestId}"/></td>
                        <td class="font-monospace">
                            <c:if test="${not empty tx.XCorrelationId}"><div>X-Correlation-Id: <carlos:encode value="${tx.XCorrelationId}"/></div></c:if>
                            <c:if test="${not empty tx.XGtwyTxId}"><div>X-GtwyTxId: <carlos:encode value="${tx.XGtwyTxId}"/></div></c:if>
                            <c:if test="${not empty tx.XLobTxId}"><div>X-LobTxId: <carlos:encode value="${tx.XLobTxId}"/></div></c:if>
                        </td>
                        <td><carlos:encode value="${tx.errorCategory}"/> <carlos:encode value="${tx.diagnosticCode}"/></td>
                    </tr>
                </c:forEach>
                <c:if test="${empty olisTransactions and not olisDemoFilterInvalid}">
                    <tr><td colspan="14" class="text-body-secondary text-center py-3"><fmt:message key="olis.transactionLog.empty"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>
</main>
</body>
</html>
