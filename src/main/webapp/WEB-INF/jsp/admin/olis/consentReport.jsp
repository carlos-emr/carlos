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
    Administration > Ontario OLIS > Consent Override Report.
    Displays PHIPA consent-override decisions from olis_consent_override_log.

    Security:
    The patient last-name filter submits via HTTP POST so PHI never appears in URL query strings,
    proxy logs, or browser history. Zero JSP scriptlets; all dynamic outputs encoded via carlos.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="reportUrl" value="${ctx}/admin/olis/consentReport"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="olis.consentReport.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/share/css/olis.css"/>
</head>
<body class="bg-light">
<main class="container-fluid py-3">
    <h1 class="h4 mb-1">
        <i class="fa-solid fa-user-shield me-2" aria-hidden="true"></i>
        <fmt:message key="olis.consentReport.heading"/>
    </h1>
    <p class="small text-body-secondary mb-3"><fmt:message key="olis.consentReport.intro"/></p>

    <section class="card mb-3">
        <div class="card-body">
            <form id="olisConsentReportFilterForm" method="post" action="${carlos:forHtmlAttribute(reportUrl)}"
                  class="row g-2 align-items-end" autocomplete="off">
                <div class="col-md-3">
                    <label for="olisPatientLastName" class="form-label small mb-1"><fmt:message key="olis.consentReport.filter.patientLastName"/></label>
                    <input id="olisPatientLastName" name="patientLastName" type="text" class="form-control form-control-sm"
                           value="${carlos:forHtmlAttribute(olisLastNameFilter)}"/>
                </div>
                <div class="col-md-2">
                    <label for="olisConsentDemographicNo" class="form-label small mb-1"><fmt:message key="olis.consentReport.filter.demographicNo"/></label>
                    <input id="olisConsentDemographicNo" name="demographicNo" type="text"
                           class="form-control form-control-sm${olisDemoFilterInvalid ? ' is-invalid' : ''}"
                           value="${carlos:forHtmlAttribute(olisDemoFilter)}"
                           aria-invalid="${olisDemoFilterInvalid ? 'true' : 'false'}"<c:if test="${olisDemoFilterInvalid}"> aria-describedby="olisConsentDemographicNoError"</c:if>/>
                    <c:if test="${olisDemoFilterInvalid}">
                        <div id="olisConsentDemographicNoError" class="invalid-feedback" role="alert"><fmt:message key="ereferral.admin.audit.error.patient"/></div>
                    </c:if>
                </div>
                <div class="col-md-2">
                    <label for="olisConsentLimit" class="form-label small mb-1"><fmt:message key="olis.consentReport.filter.limit"/></label>
                    <input id="olisConsentLimit" name="limit" type="number" min="1" max="500" class="form-control form-control-sm"
                           value="${carlos:forHtmlAttribute(olisLimit)}"/>
                </div>
                <div class="col-md-4">
                    <button type="submit" class="btn btn-primary btn-sm"><fmt:message key="olis.consentReport.btn.filter"/></button>
                    <a class="btn btn-outline-secondary btn-sm" href="${carlos:forHtmlAttribute(reportUrl)}"><fmt:message key="olis.consentReport.btn.clear"/></a>
                </div>
            </form>
        </div>
    </section>

    <section class="card">
        <div class="table-responsive">
            <table id="olisConsentReportTable" class="table table-sm table-hover align-middle mb-0 small">
                <thead class="table-light">
                <tr>
                    <th scope="col"><fmt:message key="olis.consentReport.col.createdAt"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.providerNo"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.demographicNo"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.transport"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.blockType"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.decision"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.basis"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.reason"/></th>
                    <th scope="col"><fmt:message key="olis.consentReport.col.pcoiOutcome"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${olisConsentRows}">
                    <tr>
                        <td class="text-nowrap"><carlos:encode value="${row.createdAt}"/></td>
                        <td class="font-monospace"><carlos:encode value="${row.providerNo}"/></td>
                        <td class="font-monospace"><carlos:encode value="${row.demographicNo}"/></td>
                        <td><carlos:encode value="${row.transport}"/></td>
                        <td class="font-monospace"><carlos:encode value="${row.blockType}"/></td>
                        <td><carlos:encode value="${row.decision}"/></td>
                        <td><carlos:encode value="${row.consentBasis}"/></td>
                        <td><carlos:encode value="${row.reasonText}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_ACCEPTED'}"><fmt:message key="olis.consentReport.result.accepted"/></c:when>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_REJECTED'}"><fmt:message key="olis.consentReport.result.refused"/></c:when>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_NOT_APPLIED'}"><fmt:message key="olis.consentReport.result.notApplied"/></c:when>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_FAULT'}"><fmt:message key="olis.consentReport.result.unusable"/></c:when>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_UNKNOWN'}"><fmt:message key="olis.consentReport.result.noAnswer"/></c:when>
                                <c:when test="${row.pcoiOutcomeCode eq 'HL7_NOT_SENT'}"><fmt:message key="olis.consentReport.result.notSent"/></c:when>
                                <c:otherwise><carlos:encode value="${row.pcoiOutcomeCode}"/></c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                </c:forEach>
                <c:if test="${empty olisConsentRows and not olisDemoFilterInvalid}">
                    <tr><td colspan="9" class="text-body-secondary text-center py-3"><fmt:message key="olis.consentReport.empty"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>
</main>
</body>
</html>
