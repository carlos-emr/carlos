<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later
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
<html lang="en">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.PrivateBillingStatement"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <style>
        .status-billed { background-color: #e8f4fd; }
        .status-overdue { background-color: #fff3cd; }
        .status-deleted { background-color: #f8d7da; }
        .status-default { background-color: #ffffff; }
    </style>
</head>
<body class="bg-light">
<div id="bcPrivateBillingListApp"
     class="container-fluid py-3"
     data-list-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/Statements"
     data-preview-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/StatementPreview">

    <h2 class="h4 mb-3"><fmt:message key="admin.admin.PrivateBillingStatement"/></h2>

    <div class="row g-3 align-items-center mb-3">
        <div class="col-auto">
            <label for="providerList" class="col-form-label fw-semibold">Provider:</label>
        </div>
        <div class="col-auto">
            <select id="providerList" name="providerId" class="form-select form-select-sm">
                <option value="%" <c:if test="${empty providerId or providerId == '%'}">selected="selected"</c:if>>All Providers</option>
                <c:forEach var="prov" items="${providers}">
                    <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                            <c:if test="${providerId == prov.providerNo}">selected="selected"</c:if>>
                        ${carlos:forHtml(prov.fullName)}
                    </option>
                </c:forEach>
            </select>
        </div>
        <div class="col-auto">
            <div class="form-check">
                <input id="cbBillToClinic" type="checkbox" class="form-check-input"/>
                <label for="cbBillToClinic" class="form-check-label">Bill To Clinic</label>
            </div>
        </div>
        <div class="col-auto">
            <button id="btnPrintSelected" type="button" class="btn btn-primary btn-sm" disabled="disabled">
                Print Selected
            </button>
        </div>
    </div>

    <div class="table-responsive bg-white border rounded">
        <table class="table table-sm table-bordered table-hover align-middle mb-0">
            <thead class="table-light">
            <tr>
                <th scope="col" class="text-center">
                    <input id="master" type="checkbox" class="form-check-input" aria-label="Select all statements"/>
                </th>
                <th scope="col">Patient</th>
                <th scope="col">Recipient</th>
                <th scope="col">Provider</th>
                <th scope="col">Status</th>
                <th scope="col" class="text-end">Items</th>
                <th scope="col" class="text-end">Balance</th>
                <th scope="col" class="text-center">Action</th>
            </tr>
            </thead>
            <tbody>
            <c:choose>
                <c:when test="${empty bills}">
                    <tr>
                        <td colspan="8" class="text-center text-muted py-3">No unpaid private billing statements found.</td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <c:forEach var="bill" items="${bills}">
                        <c:choose>
                            <c:when test="${bill.billingStatus() == 'B'}"><c:set var="rowCss" value="status-billed"/></c:when>
                            <c:when test="${bill.billingStatus() == 'O'}"><c:set var="rowCss" value="status-overdue"/></c:when>
                            <c:when test="${bill.billingStatus() == 'D'}"><c:set var="rowCss" value="status-deleted"/></c:when>
                            <c:otherwise><c:set var="rowCss" value="status-default"/></c:otherwise>
                        </c:choose>
                        <tr class="${rowCss}">
                            <td class="text-center">
                                <input type="checkbox"
                                       class="form-check-input case"
                                       data-demographic-no="${carlos:forHtmlAttribute(bill.demographicNo())}"
                                       data-recipient-id="${carlos:forHtmlAttribute(bill.recipientId())}"
                                       aria-label="Select statement for ${carlos:forHtmlAttribute(bill.demographicName())}"/>
                            </td>
                            <td>${carlos:forHtml(bill.demographicName())}</td>
                            <td>
                                <c:choose>
                                    <c:when test="${not empty bill.recipientName()}">${carlos:forHtml(bill.recipientName())}</c:when>
                                    <c:otherwise>${carlos:forHtml(bill.demographicName())}</c:otherwise>
                                </c:choose>
                            </td>
                            <td>${carlos:forHtml(bill.providerName())}</td>
                            <td>${carlos:forHtml(bill.billingStatus())}</td>
                            <td class="text-end">
                                <c:url var="reprocessUrl" value="/billing/CA/BC/reprocessBill">
                                    <c:param name="showPRIV" value="show"/>
                                    <c:param name="providerview" value="ALL"/>
                                    <c:param name="verCode" value="V03"/>
                                    <c:param name="Submit" value="Create Report"/>
                                    <c:param name="xml_vdate" value=""/>
                                    <c:param name="xml_appointment_date" value=""/>
                                    <c:param name="demographicNo" value="${bill.demographicNo()}"/>
                                    <c:param name="filterPatient" value="true"/>
                                    <c:param name="submitted" value="yes"/>
                                </c:url>
                                <a href="${carlos:forHtmlAttribute(reprocessUrl)}">${carlos:forHtml(bill.itemCount())}</a>
                            </td>
                            <td class="text-end">
                                <fmt:formatNumber value="${bill.balance()}" type="currency"/>
                            </td>
                            <td class="text-center">
                                <button type="button"
                                        class="btn btn-outline-primary btn-sm btn-print-single"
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
<script src="${pageContext.request.contextPath}/js/bc-private-billing-statements.js"></script>
</body>
</html>
