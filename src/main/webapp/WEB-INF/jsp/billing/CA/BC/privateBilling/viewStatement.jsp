<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Purpose: Display unpaid BC private billing statement summaries with provider filtering
             and batch/single print preview selection.
    Features: Scriptlet-free JSTL/EL rendering, OWASP encoding via CARLOS taglib,
              en_CA currency formatting, and semantic CARLOS DOM controls.
    Parameters: Request attributes providers, providerId, and bills populated by
                BcPrivateBillingStatementController.
    @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_billing" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_billing"/>
</security:oscarSec>
<fmt:setLocale value="en_CA"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.PrivateBillingStatement"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div id="carlos-bc-private-billing-container"
     class="container-fluid py-3"
     data-list-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/Statements"
     data-preview-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/StatementPreview"
     data-provider-id="${carlos:forHtmlAttribute(providerId)}">
    <div class="d-flex flex-wrap justify-content-between align-items-center mb-3">
        <h1 class="h4 mb-0"><fmt:message key="admin.admin.PrivateBillingStatement"/></h1>
    </div>

    <div class="card shadow-sm mb-3">
        <div class="card-body d-flex flex-wrap align-items-end gap-3">
            <div>
                <label for="carlos-bc-provider-filter" class="form-label mb-1 fw-semibold">Billing Provider</label>
                <select id="carlos-bc-provider-filter" name="providerId" class="form-select form-select-sm">
                    <option value="%" <c:if test="${empty providerId or providerId eq '%'}">selected="selected"</c:if>>All Providers</option>
                    <c:forEach var="provider" items="${providers}">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}"
                                <c:if test="${provider.providerNo eq providerId}">selected="selected"</c:if>>
                            ${carlos:forHtml(provider.fullName)}
                        </option>
                    </c:forEach>
                </select>
            </div>

            <div class="form-check mb-1">
                <input id="carlos-bc-bill-to-clinic" type="checkbox" class="form-check-input"/>
                <label for="carlos-bc-bill-to-clinic" class="form-check-label">Bill To Clinic</label>
            </div>

            <div class="ms-auto">
                <button id="carlos-bc-print-selected" type="button" class="btn btn-primary btn-sm" disabled="disabled">
                    Print Selected
                </button>
            </div>
        </div>
    </div>

    <div class="card shadow-sm">
        <div class="table-responsive">
            <table class="table table-sm table-striped table-hover align-middle mb-0">
                <thead class="table-light">
                <tr>
                    <th scope="col" class="text-center">
                        <input id="carlos-bc-select-all" type="checkbox" class="form-check-input" aria-label="Select all statements"/>
                    </th>
                    <th scope="col">Patient</th>
                    <th scope="col">Billing Provider</th>
                    <th scope="col">Recipient</th>
                    <th scope="col">Status</th>
                    <th scope="col" class="text-center">Items</th>
                    <th scope="col" class="text-end">Balance</th>
                    <th scope="col">Latest Billing Date</th>
                    <th scope="col" class="text-end">Actions</th>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${empty bills}">
                        <tr>
                            <td colspan="9" class="text-center text-muted py-4">No unpaid private billing statements found.</td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach var="bill" items="${bills}">
                            <tr>
                                <td class="text-center">
                                    <input type="checkbox"
                                           class="form-check-input carlos-bc-statement-checkbox"
                                           data-demographic-no="${carlos:forHtmlAttribute(bill.demographicNo())}"
                                           data-recipient-id="${carlos:forHtmlAttribute(bill.recipientId())}"
                                           aria-label="Select statement for ${carlos:forHtmlAttribute(bill.demographicName())}"/>
                                </td>
                                <td>${carlos:forHtml(bill.demographicName())}</td>
                                <td>${carlos:forHtml(bill.providerName())}</td>
                                <td>
                                    <c:choose>
                                        <c:when test="${not empty bill.recipientName()}">
                                            ${carlos:forHtml(bill.recipientName())}
                                        </c:when>
                                        <c:otherwise>
                                            Patient
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td>
                                    <c:choose>
                                        <c:when test="${bill.billingStatus() eq 'B'}">
                                            <span class="badge text-bg-primary">Billed</span>
                                        </c:when>
                                        <c:when test="${bill.billingStatus() eq 'O'}">
                                            <span class="badge text-bg-warning">Open</span>
                                        </c:when>
                                        <c:when test="${bill.billingStatus() eq 'D'}">
                                            <span class="badge text-bg-secondary">Deleted</span>
                                        </c:when>
                                        <c:otherwise>
                                            <span class="badge text-bg-light text-dark border">${carlos:forHtml(bill.billingStatus())}</span>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td class="text-center">
                                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?showPRIV=show&amp;providerview=ALL&amp;verCode=V03&amp;Submit=Create+Report&amp;xml_vdate=&amp;xml_appointment_date=&amp;demographicNo=${carlos:forUriComponent(bill.demographicNo())}&amp;filterPatient=true&amp;submitted=yes">
                                        ${carlos:forHtml(bill.itemCount())}
                                    </a>
                                </td>
                                <td class="text-end">
                                    <fmt:formatNumber value="${bill.balance()}" type="currency"/>
                                </td>
                                <td>${carlos:forHtml(bill.latestBillingDate())}</td>
                                <td class="text-end">
                                    <button type="button"
                                            class="btn btn-outline-primary btn-sm carlos-bc-print-row"
                                            data-demographic-no="${carlos:forHtmlAttribute(bill.demographicNo())}"
                                            data-recipient-id="${carlos:forHtmlAttribute(bill.recipientId())}">
                                        Print
                                    </button>
                                </td>
                            </tr>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
                </tbody>
            </table>
        </div>
    </div>
</div>
<script src="${pageContext.request.contextPath}/share/javascript/carlosCsrfForm.js"></script>
<script src="${pageContext.request.contextPath}/js/bc-private-billing-statements.js"></script>
</body>
</html>
