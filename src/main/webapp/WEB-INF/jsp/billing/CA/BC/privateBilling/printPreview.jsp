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
    <style>
        .statement-page {
            background: #ffffff;
            border: 1px solid #dee2e6;
            padding: 1.5rem;
            margin-bottom: 1.5rem;
            page-break-after: always;
        }
        .statement-page:last-of-type {
            page-break-after: auto;
        }
        .preline-block {
            white-space: pre-line;
        }
        @media print {
            .no-print {
                display: none !important;
            }
            .statement-page {
                border: none;
                padding: 0;
                margin: 0;
            }
        }
    </style>
</head>
<body class="bg-light">
<div class="container py-3">
    <div id="bcPrivateBillingPreviewToolbar"
         class="no-print d-flex flex-wrap align-items-center gap-3 mb-3 p-2 bg-white border rounded"
         data-list-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/Statements"
         data-preview-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/privateBilling/StatementPreview"
         data-bill-ids="${carlos:forHtmlAttribute(billIds)}">
        <button id="btnPrintStatements" type="button" class="btn btn-primary btn-sm">Print</button>
        <button id="btnBackToStatements" type="button" class="btn btn-secondary btn-sm">Go Back</button>
        <div class="form-check mb-0">
            <input id="cbPreviewBillToClinic"
                   type="checkbox"
                   class="form-check-input"
                   <c:if test="${billToClinic}">checked="checked"</c:if>/>
            <label for="cbPreviewBillToClinic" class="form-check-label">Bill To Clinic</label>
        </div>
    </div>

    <c:forEach var="statement" items="${patientBills}">
        <section class="statement-page">
            <header class="d-flex justify-content-between align-items-start border-bottom pb-2 mb-3">
                <div>
                    <c:choose>
                        <c:when test="${statement.clinic().custom()}">
                            <div class="preline-block fw-semibold">${carlos:forHtml(statement.clinic().customText())}</div>
                        </c:when>
                        <c:otherwise>
                            <h1 class="h5 mb-1">${carlos:forHtml(statement.clinic().clinicName())}</h1>
                            <div class="small">${carlos:forHtml(statement.clinic().addressLine())}</div>
                            <c:if test="${not empty statement.clinic().phone()}">
                                <div class="small">Telephone: ${carlos:forHtml(statement.clinic().phone())}</div>
                            </c:if>
                            <c:if test="${not empty statement.clinic().fax()}">
                                <div class="small">Fax: ${carlos:forHtml(statement.clinic().fax())}</div>
                            </c:if>
                        </c:otherwise>
                    </c:choose>
                </div>
                <div class="text-end">
                    <div class="fw-bold">STATEMENT OF ACCOUNT</div>
                    <div class="small">Date: ${carlos:forHtml(date)}</div>
                </div>
            </header>

            <div class="row mb-3">
                <div class="col-md-6">
                    <div class="fw-semibold border-bottom mb-1">Billing To</div>
                    <div>${carlos:forHtml(statement.recipient().name())}</div>
                    <c:if test="${not empty statement.recipient().address()}">
                        <div>${carlos:forHtml(statement.recipient().address())}</div>
                    </c:if>
                    <div>
                        ${carlos:forHtml(statement.recipient().city())}<c:if test="${not empty statement.recipient().province()}">, ${carlos:forHtml(statement.recipient().province())}</c:if>
                        ${carlos:forHtml(statement.recipient().postal())}
                    </div>
                </div>
                <div class="col-md-6">
                    <div class="fw-semibold border-bottom mb-1">Patient</div>
                    <div>${carlos:forHtml(statement.patientName())}</div>
                    <c:if test="${not empty statement.patientAddress()}">
                        <div>${carlos:forHtml(statement.patientAddress())}</div>
                    </c:if>
                    <div>
                        ${carlos:forHtml(statement.patientCity())}<c:if test="${not empty statement.patientProvince()}">, ${carlos:forHtml(statement.patientProvince())}</c:if>
                        ${carlos:forHtml(statement.patientPostal())}
                    </div>
                    <c:if test="${not empty statement.patientDob()}">
                        <div class="small">DOB: ${carlos:forHtml(statement.patientDob())}</div>
                    </c:if>
                </div>
            </div>

            <table class="table table-sm table-bordered mb-3">
                <thead class="table-light">
                <tr>
                    <th scope="col">Invoice</th>
                    <th scope="col">Date</th>
                    <th scope="col">Practitioner</th>
                    <th scope="col">GST #</th>
                    <th scope="col">Service Code</th>
                    <th scope="col">Description</th>
                    <th scope="col" class="text-end">GST Amount</th>
                    <th scope="col" class="text-end">Amount</th>
                    <th scope="col" class="text-end">Received</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="item" items="${statement.items()}">
                    <tr>
                        <td>${carlos:forHtml(item.billingNo())}</td>
                        <td>${carlos:forHtml(item.billingDate())}</td>
                        <td>${carlos:forHtml(item.practitionerName())}</td>
                        <td>${carlos:forHtml(item.gstNo())}</td>
                        <td>${carlos:forHtml(item.serviceCode())}</td>
                        <td>${carlos:forHtml(item.description())}</td>
                        <td class="text-end"><fmt:formatNumber value="${item.gstAmount()}" type="currency"/></td>
                        <td class="text-end"><fmt:formatNumber value="${item.amount()}" type="currency"/></td>
                        <td class="text-end"><fmt:formatNumber value="${item.received()}" type="currency"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>

            <div class="row mb-3">
                <div class="col-md-7">
                    <div class="border p-2 h-100">
                        <div class="fw-semibold border-bottom mb-1">Please Make Cheque Payable To:</div>
                        <c:if test="${not empty statement.payeeInfo()}">
                            <div class="preline-block mb-1">${carlos:forHtml(statement.payeeInfo())}</div>
                        </c:if>
                        <c:if test="${statement.displayClinicInfo()}">
                            <c:choose>
                                <c:when test="${statement.clinic().custom()}">
                                    <div class="preline-block">${carlos:forHtml(statement.clinic().customText())}</div>
                                </c:when>
                                <c:otherwise>
                                    <div>${carlos:forHtml(statement.clinic().clinicName())}</div>
                                    <div>${carlos:forHtml(statement.clinic().addressLine())}</div>
                                    <c:if test="${not empty statement.clinic().phone()}">
                                        <div>Telephone: ${carlos:forHtml(statement.clinic().phone())}</div>
                                    </c:if>
                                    <c:if test="${not empty statement.clinic().fax()}">
                                        <div>Fax: ${carlos:forHtml(statement.clinic().fax())}</div>
                                    </c:if>
                                </c:otherwise>
                            </c:choose>
                        </c:if>
                    </div>
                </div>
                <div class="col-md-5">
                    <table class="table table-sm table-borderless mb-0">
                        <tbody>
                        <tr>
                            <th scope="row" class="text-end">Subtotal:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().subtotal()}" type="currency"/></td>
                        </tr>
                        <tr>
                            <th scope="row" class="text-end">Total GST:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().totalGst()}" type="currency"/></td>
                        </tr>
                        <tr>
                            <th scope="row" class="text-end">Total:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().grandTotal()}" type="currency"/></td>
                        </tr>
                        <tr>
                            <th scope="row" class="text-end">Payments:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().totalPayments()}" type="currency"/></td>
                        </tr>
                        <tr>
                            <th scope="row" class="text-end">Refunds:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().refunds()}" type="currency"/></td>
                        </tr>
                        <tr class="border-top fw-bold">
                            <th scope="row" class="text-end">Balance:</th>
                            <td class="text-end"><fmt:formatNumber value="${statement.totals().balance()}" type="currency"/></td>
                        </tr>
                        </tbody>
                    </table>
                </div>
            </div>

            <div class="mb-3">
                <label class="form-label fw-semibold small" for="comment_${carlos:forHtmlAttribute(statement.demographicNo())}">Comments</label>
                <textarea id="comment_${carlos:forHtmlAttribute(statement.demographicNo())}"
                          class="form-control form-control-sm"
                          rows="2"></textarea>
            </div>

            <footer class="small text-muted border-top pt-2">
                CONFIDENTIAL: This statement contains private billing information intended solely for the named recipient.
            </footer>
        </section>
    </c:forEach>
</div>
<script src="${pageContext.request.contextPath}/share/javascript/carlosCsrfForm.js"></script>
<script src="${pageContext.request.contextPath}/js/bc-private-billing-statements.js"></script>
</body>
</html>
