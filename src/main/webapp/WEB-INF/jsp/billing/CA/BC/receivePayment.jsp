<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <fmt:message key="oscar.billing.CA.BC.title" var="receivePaymentTitle"/>
    <fmt:message key="oscar.billing.CA.BC.received" var="receivedLabel"/>
    <fmt:message key="oscar.billing.CA.BC.credit" var="creditLabel"/>
    <fmt:message key="oscar.billing.CA.BC.invoice" var="invoiceLabel"/>
    <fmt:message key="oscar.billing.CA.BC.lineNo" var="lineNoLabel"/>
    <fmt:message key="oscar.billing.CA.BC.amount" var="amountLabel"/>
    <fmt:message key="oscar.billing.CA.BC.method" var="methodLabel"/>
    <fmt:message key="global.btnClose" var="closeLabel"/>
    <fmt:message key="global.btnSubmit" var="submitLabel"/>
    <title><carlos:encode value="${receivePaymentTitle}"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/receivePayment.js" defer="defer"/>
</head>
<body>
<c:if test="${not empty receivePaymentForm.received}">
    <fieldset>
        <legend><carlos:encode value="${receivedLabel}"/></legend>
        <div class="msgDisplay">
            <carlos:encode value="${receivePaymentForm.received}"/>
            <carlos:encode value="${creditLabel}"/> &nbsp; <carlos:encode value="${invoiceLabel}"/>
            <carlos:encode value="${receivePaymentForm.billNo}"/> &nbsp; <carlos:encode value="${lineNoLabel}"/>
            <carlos:encode value="${receivePaymentForm.billingmasterNo}"/>
        </div>
        <div align="center">
            <button type="button" data-on-click="billing.receivePayment.closeAndRefresh">
                <carlos:encode value="${closeLabel}"/>
            </button>
        </div>
    </fieldset>
</c:if>
<c:if test="${empty receivePaymentForm.received}">
    <form action="${pageContext.request.contextPath}/billing/CA/BC/receivePaymentAction" method="post">
        <input type="hidden" name="carlosFormSubmission"
               value="${carlos:forHtmlAttribute(formSubmissionToken)}"/>
        <input type="hidden" name="billingmasterNo" id="billingmasterNo"
               value="${carlos:forHtmlAttribute(receivePaymentForm.billingmasterNo)}"/>
        <input type="hidden" name="billNo" id="billNo"
               value="${carlos:forHtmlAttribute(receivePaymentForm.billNo)}"/>

        <fieldset>
            <legend><carlos:encode value="${receivePaymentTitle}"/></legend>
            <c:forEach var="err" items="${actionErrors}">
                <p class="msgDisplay" id="receivePaymentError"><carlos:encode value="${err}"/></p>
            </c:forEach>
            <div class="msgDisplay">
                <p><carlos:encode value="${invoiceLabel}"/>
                    <carlos:encode value="${receivePaymentForm.billNo}"/></p>
                <p><carlos:encode value="${lineNoLabel}"/>
                    <carlos:encode value="${receivePaymentForm.billingmasterNo}"/></p>
            </div>
            <p><label><carlos:encode value="${amountLabel}"/>
                <input type="text" maxlength="7" name="amountReceived"/>
            </label></p>
            <p>
                <label><carlos:encode value="${methodLabel}"/>
                    <select name="paymentMethod" id="paymentMethod">
                        <c:forEach var="method" items="${paymentMethodList}">
                            <option value="${carlos:forHtmlAttribute(method.id)}"><carlos:encode value="${method.paymentType}"/></option>
                        </c:forEach>
                    </select>
                </label>
            </p>
            <p><input type="submit" value="${carlos:forHtmlAttribute(submitLabel)}"/></p>
        </fieldset>
    </form>
</c:if>
</body>
</html>
