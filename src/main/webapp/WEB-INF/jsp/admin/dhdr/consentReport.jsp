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



    DHDR temporary consent unblock report: Administration > Ontario DHDR > Consent unblock report
    (OntarioMD DHDR13.02, plan section 11.5).

    Purpose: lists every answer to the DHDR consent prompt, most recent first, with its date and
    time, the user's name, the patient's number, name and health card number, the choice made
    and the reason given, how the step ended, and the blocked search it answered (DHDR15.02 d to
    f). Searchable by patient last name, patient number and date.

    Parameters: reads only the "model" request attribute (DhdrConsentReportViewModel), set by
    DhdrAuditController (GET or POST admin/dhdr/consentReport) after its
    _admin.dhdr.audit read check.

    Security: the filters and the page number are posted, never put in the address, because a
    last name may identify a patient. Both forms are real POST forms with an action, so
    CSRFGuard adds its token. Every value is encoded with the carlos encoder for its place. No
    inline script.

    @since 2026-12-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="dhdr.consentReport.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container-fluid py-3">
    <h1 class="h4 mb-1"><i class="fa-solid fa-user-shield me-2" aria-hidden="true"></i><fmt:message key="dhdr.consentReport.heading"/></h1>
    <p class="small text-body-secondary mb-3"><fmt:message key="dhdr.consentReport.intro"/></p>

    <c:if test="${not empty model.notice}">
        <div id="dhdrReportNotice" class="alert alert-${carlos:forHtmlAttribute(model.notice.level)}" role="alert">
            <carlos:encode value="${model.notice.text}"/>
        </div>
    </c:if>

    <section class="card mb-3" aria-labelledby="dhdrReportFiltersHeading">
        <div class="card-header"><h2 id="dhdrReportFiltersHeading" class="h6 mb-0"><fmt:message key="dhdr.audit.filtersHeading"/></h2></div>
        <div class="card-body">
            <form id="dhdrReportFilters" method="post" action="${ctx}/admin/dhdr/consentReport" class="row g-3 align-items-start"
                  autocomplete="off" novalidate>
                <c:set var="field" value="lastName"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-3"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="demographicNo"/><c:set var="fieldType" value="text"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="from"/><c:set var="fieldType" value="date"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <c:set var="field" value="to"/><c:set var="fieldType" value="date"/><c:set var="fieldWidth" value="col-md-2"/>
                <%@ include file="auditFilterField.jspf" %>
                <div class="col-md-3 pt-md-4">
                    <button type="submit" class="btn btn-primary btn-sm"><i class="fa-solid fa-magnifying-glass me-1" aria-hidden="true"></i><fmt:message key="dhdr.audit.btn.search"/></button>
                    <c:if test="${model.filtered}">
                        <a class="btn btn-outline-secondary btn-sm" href="${ctx}/admin/dhdr/consentReport"><i class="fa-solid fa-xmark me-1" aria-hidden="true"></i><fmt:message key="dhdr.audit.btn.clear"/></a>
                    </c:if>
                </div>
            </form>
        </div>
    </section>

    <section class="card" aria-labelledby="dhdrReportListHeading">
        <div class="card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
            <h2 id="dhdrReportListHeading" class="h6 mb-0"><fmt:message key="dhdr.consentReport.listHeading"/></h2>
            <span id="dhdrReportSummary" class="small text-body-secondary"><carlos:encode value="${model.pager.summary}"/></span>
        </div>
        <div class="table-responsive">
            <table id="dhdrReportTable" class="table table-sm table-hover align-middle mb-0 small">
                <caption class="visually-hidden"><fmt:message key="dhdr.consentReport.listHeading"/></caption>
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.when"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.user"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.patientNo"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.patient"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.healthCard"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.choice"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.outcome"/></th>
                    <th scope="col"><fmt:message key="dhdr.consentReport.col.search"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${model.rows}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${row.when}"/></td>
                        <td>
                            <carlos:encode value="${row.userName}"/>
                            <c:if test="${not empty row.providerNo}"><div class="text-body-secondary">(<carlos:encode value="${row.providerNo}"/>)</div></c:if>
                        </td>
                        <td class="font-monospace"><carlos:encode value="${row.patientNo}"/></td>
                        <td><carlos:encode value="${row.patientName}"/></td>
                        <td class="font-monospace text-nowrap"><carlos:encode value="${row.healthCard}"/></td>
                        <td>
                            <carlos:encode value="${row.choice}"/>
                            <c:if test="${not empty row.reason}">
                                <div class="text-body-secondary"><span class="visually-hidden"><fmt:message key="dhdr.consentReport.reason"/> </span><carlos:encode value="${row.reason}"/></div>
                            </c:if>
                        </td>
                        <td>
                            <span class="badge text-bg-${carlos:forHtmlAttribute(row.outcomeLevel)}"><carlos:encode value="${row.outcome}"/></span>
                            <c:if test="${not empty row.closeStatus}">
                                <div class="text-body-secondary"><carlos:encode value="${row.closeStatus}"/></div>
                            </c:if>
                        </td>
                        <td>
                            <c:choose>
                                <c:when test="${empty row.searchId}"><span class="text-body-secondary"><fmt:message key="dhdr.consentReport.searchGone"/></span></c:when>
                                <c:otherwise>
                                    <div class="font-monospace text-break"><carlos:encode value="${row.searchId}"/></div>
                                    <div class="text-body-secondary"><carlos:encode value="${row.searchType}"/> &middot; <carlos:encode value="${row.searchStatus}"/></div>
                                </c:otherwise>
                            </c:choose>
                            <c:if test="${not empty row.resubmit}">
                                <div class="text-body-secondary"><fmt:message key="dhdr.consentReport.resubmit"/> <carlos:encode value="${row.resubmit}"/></div>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                <c:if test="${empty model.rows}">
                    <tr><td colspan="8" class="text-center text-body-secondary py-3"><fmt:message key="dhdr.consentReport.empty"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
        <c:if test="${not empty model.pager.links}">
            <div class="card-footer">
                <%-- The page number is posted with the filters in force, so no filter reaches the address. --%>
                <form id="dhdrReportPaging" method="post" action="${ctx}/admin/dhdr/consentReport">
                    <c:forEach var="filter" items="${model.filters}">
                        <input type="hidden" name="${carlos:forHtmlAttribute(filter.key)}" value="${carlos:forHtmlAttribute(filter.value)}"/>
                    </c:forEach>
                    <nav aria-label="<fmt:message key='dhdr.audit.pager.label'/>">
                        <ul class="pagination pagination-sm flex-wrap mb-0">
                            <c:forEach var="link" items="${model.pager.links}">
                                <li class="page-item${link.active ? ' active' : ''}${link.disabled and not link.active ? ' disabled' : ''}">
                                    <c:choose>
                                        <c:when test="${link.kind eq 'GAP'}"><span class="page-link">&hellip;</span></c:when>
                                        <c:when test="${link.active}"><span class="page-link" aria-current="page"><carlos:encode value="${link.label}"/></span></c:when>
                                        <c:when test="${link.kind eq 'PREVIOUS'}">
                                            <button type="submit" name="page" value="${carlos:forHtmlAttribute(link.page)}" class="page-link"${link.disabled ? ' disabled' : ''}
                                                    aria-label="<fmt:message key='dhdr.audit.pager.previous'/>"><i class="fa-solid fa-angle-left" aria-hidden="true"></i></button>
                                        </c:when>
                                        <c:when test="${link.kind eq 'NEXT'}">
                                            <button type="submit" name="page" value="${carlos:forHtmlAttribute(link.page)}" class="page-link"${link.disabled ? ' disabled' : ''}
                                                    aria-label="<fmt:message key='dhdr.audit.pager.next'/>"><i class="fa-solid fa-angle-right" aria-hidden="true"></i></button>
                                        </c:when>
                                        <c:otherwise>
                                            <button type="submit" name="page" value="${carlos:forHtmlAttribute(link.page)}" class="page-link"><carlos:encode value="${link.label}"/></button>
                                        </c:otherwise>
                                    </c:choose>
                                </li>
                            </c:forEach>
                        </ul>
                    </nav>
                </form>
            </div>
        </c:if>
    </section>
</main>
</body>
</html>
