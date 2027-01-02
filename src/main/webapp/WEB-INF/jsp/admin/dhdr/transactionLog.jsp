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



    DHDR transaction log: Administration > Ontario DHDR > Transaction log (DHDR15.01, CM07.01,
    OAG04.01, plan section 11.5).

    Purpose: two lists, each paged on the server: one row per DHDR interaction and one row per
    Context Management interaction, most recent first, each with the identifiers CARLOS sent and
    received (X-Request-Id, the gateway's identifier, X-Correlation-Id, X-LobTxId and the
    support reference) and the messages returned. Filtered by date, user, patient number,
    outcome (DHDR list only) and reference.

    Parameters: reads only the "model" request attribute (DhdrTransactionLogViewModel), set by
    DhdrAuditController (GET admin/dhdr/transactionLog) after its _admin.dhdr.audit
    read check. The filter form is a GET form: none of its fields is a name, and the log holds
    no names or health card numbers.

    Security: every value, including text returned by DHDR or CMS, is encoded with the carlos
    encoder for its place; the paging addresses are built and encoded by the assembler and
    encoded again for the attribute. No inline script; details use the native details element.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="logUrl" value="${ctx}/admin/dhdr/transactionLog"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="dhdr.transactionLog.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container-fluid py-3">
    <h1 class="h4 mb-1"><i class="fa-solid fa-list-check me-2" aria-hidden="true"></i><fmt:message key="dhdr.transactionLog.heading"/></h1>
    <p class="small text-body-secondary mb-3"><fmt:message key="dhdr.transactionLog.intro"/></p>

    <c:if test="${not empty model.notice}">
        <div id="dhdrLogNotice" class="alert alert-${carlos:forHtmlAttribute(model.notice.level)}" role="alert">
            <carlos:encode value="${model.notice.text}"/>
        </div>
    </c:if>

    <section class="card mb-3" aria-labelledby="dhdrLogFiltersHeading">
        <div class="card-header"><h2 id="dhdrLogFiltersHeading" class="h6 mb-0"><fmt:message key="dhdr.audit.filtersHeading"/></h2></div>
        <div class="card-body">
            <form id="dhdrLogFilters" method="get" action="${logUrl}" class="row g-3 align-items-start" autocomplete="off" novalidate>
                <c:set var="field" value="from"/><c:set var="fieldType" value="date"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="to"/><c:set var="fieldType" value="date"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="providerNo"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-1"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="demographicNo"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-1"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="outcome"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="reference"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <div class="col-md-2 pt-md-4">
                    <button type="submit" class="btn btn-primary btn-sm"><i class="fa-solid fa-magnifying-glass me-1" aria-hidden="true"></i><fmt:message key="dhdr.audit.btn.search"/></button>
                    <a class="btn btn-outline-secondary btn-sm" href="${carlos:forHtmlAttribute(logUrl)}"><i class="fa-solid fa-xmark me-1" aria-hidden="true"></i><fmt:message key="dhdr.audit.btn.clear"/></a>
                </div>
            </form>
            <c:if test="${not empty model.outcomeNote}">
                <p class="small text-body-secondary mt-2 mb-0"><i class="fa-solid fa-circle-info me-1" aria-hidden="true"></i><carlos:encode value="${model.outcomeNote}"/></p>
            </c:if>
        </div>
    </section>

    <section class="card mb-3" aria-labelledby="dhdrLogDhdrHeading">
        <div class="card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
            <h2 id="dhdrLogDhdrHeading" class="h6 mb-0"><fmt:message key="dhdr.transactionLog.dhdrHeading"/></h2>
            <span id="dhdrLogDhdrSummary" class="small text-body-secondary"><carlos:encode value="${model.dhdrPager.summary}"/></span>
        </div>
        <div class="table-responsive">
            <table id="dhdrLogDhdrTable" class="table table-sm table-hover align-middle mb-0 small">
                <caption class="visually-hidden"><fmt:message key="dhdr.transactionLog.dhdrHeading"/></caption>
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.started"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.user"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.patientNo"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.type"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.status"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.outcome"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.results"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.requestId"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.details"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${model.dhdrRows}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${row.started}"/></td>
                        <td><carlos:encode value="${row.user}"/></td>
                        <td class="font-monospace"><carlos:encode value="${row.patientNo}"/></td>
                        <td><carlos:encode value="${row.type}"/></td>
                        <td>
                            <span class="badge text-bg-${carlos:forHtmlAttribute(row.statusLevel)}"><carlos:encode value="${row.status}"/></span>
                            <c:if test="${not empty row.httpStatus}"><span class="text-body-secondary">HTTP <carlos:encode value="${row.httpStatus}"/></span></c:if>
                        </td>
                        <td class="font-monospace"><carlos:encode value="${row.outcome}"/></td>
                        <td><carlos:encode value="${row.results}"/></td>
                        <td class="font-monospace text-break"><carlos:encode value="${row.requestId}"/></td>
                        <td>
                            <c:if test="${not empty row.details}">
                                <details>
                                    <summary><fmt:message key="dhdr.transactionLog.showDetails"/></summary>
                                    <dl class="row mb-0 mt-1">
                                        <c:forEach var="detail" items="${row.details}">
                                            <dt class="col-sm-4 fw-normal text-body-secondary"><carlos:encode value="${detail.label}"/></dt>
                                            <dd class="col-sm-8 mb-1 text-break"><carlos:encode value="${detail.value}"/></dd>
                                        </c:forEach>
                                    </dl>
                                </details>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                <c:if test="${empty model.dhdrRows}">
                    <tr><td colspan="9" class="text-center text-body-secondary py-3"><fmt:message key="dhdr.transactionLog.empty"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
        <c:if test="${not empty model.dhdrPager.links}">
            <div class="card-footer">
                <c:set var="pager" value="${model.dhdrPager}"/>
                <c:set var="pagerLabel" value="dhdr.transactionLog.dhdrHeading"/>
                <%@ include file="auditPagerLinks.jspf" %>
            </div>
        </c:if>
    </section>

    <section class="card" aria-labelledby="dhdrLogCmsHeading">
        <div class="card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
            <h2 id="dhdrLogCmsHeading" class="h6 mb-0"><fmt:message key="dhdr.transactionLog.cmsHeading"/></h2>
            <span id="dhdrLogCmsSummary" class="small text-body-secondary"><carlos:encode value="${model.cmsPager.summary}"/></span>
        </div>
        <div class="table-responsive">
            <table id="dhdrLogCmsTable" class="table table-sm table-hover align-middle mb-0 small">
                <caption class="visually-hidden"><fmt:message key="dhdr.transactionLog.cmsHeading"/></caption>
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.at"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.user"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.patientNo"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.action"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.attempt"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.status"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.requestId"/></th>
                    <th scope="col"><fmt:message key="dhdr.transactionLog.col.details"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${model.cmsRows}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${row.at}"/></td>
                        <td><carlos:encode value="${row.user}"/></td>
                        <td class="font-monospace"><carlos:encode value="${row.patientNo}"/></td>
                        <td><carlos:encode value="${row.action}"/></td>
                        <td><carlos:encode value="${row.attempt}"/></td>
                        <td>
                            <span class="badge text-bg-${carlos:forHtmlAttribute(row.statusLevel)}"><carlos:encode value="${row.status}"/></span>
                            <c:if test="${not empty row.httpStatus}"><span class="text-body-secondary">HTTP <carlos:encode value="${row.httpStatus}"/></span></c:if>
                        </td>
                        <td class="font-monospace text-break"><carlos:encode value="${row.requestId}"/></td>
                        <td>
                            <c:if test="${not empty row.details}">
                                <details>
                                    <summary><fmt:message key="dhdr.transactionLog.showDetails"/></summary>
                                    <dl class="row mb-0 mt-1">
                                        <c:forEach var="detail" items="${row.details}">
                                            <dt class="col-sm-4 fw-normal text-body-secondary"><carlos:encode value="${detail.label}"/></dt>
                                            <dd class="col-sm-8 mb-1 text-break"><carlos:encode value="${detail.value}"/></dd>
                                        </c:forEach>
                                    </dl>
                                </details>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                <c:if test="${empty model.cmsRows}">
                    <tr><td colspan="8" class="text-center text-body-secondary py-3"><fmt:message key="dhdr.transactionLog.empty"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
        <c:if test="${not empty model.cmsPager.links}">
            <div class="card-footer">
                <c:set var="pager" value="${model.cmsPager}"/>
                <c:set var="pagerLabel" value="dhdr.transactionLog.cmsHeading"/>
                <%@ include file="auditPagerLinks.jspf" %>
            </div>
        </c:if>
    </section>
</main>
</body>
</html>
