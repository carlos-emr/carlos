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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.fee.invalidPrice" var="invalidPriceMessage"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Add Private Billing Code</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingCodeAdmin.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingAddCode.js" defer="defer"/>
</head>
<body>
<h3>Add Private Billing Code</h3>
<div class="container-fluid card card-body bg-body-tertiary">
    <form name="BillingAddCodeForm" action="${pageContext.request.contextPath}/billing/CA/BC/billingAddPrivateCode" method="post" data-on-submit="billing.bc.fee.checkUnits" data-invalid-price-message="${carlos:forHtmlAttribute(invalidPriceMessage)}">
        <c:if test="${not empty returnMessage}">
            <div class="bc-fee-message"><carlos:encode value="${returnMessage}"/></div>
        </c:if>

        Service Code: <br>
        A-<input type="text" name="code" maxlength="9" class="bc-fee-code-input" value="${carlos:forHtmlAttribute(serviceCodeForm.code)}"/>
        <div class="bc-fee-prefix-note"><small>Private Codes will be prefixed with 'A' by default</small></div>

        Description:<br>
        <input type="text" name="desc" id="desc" value="${carlos:forHtmlAttribute(serviceCodeForm.desc)}" /><br>

        Price:<br>
        <input type="text" name="value" id="value" value="${carlos:forHtmlAttribute(serviceCodeForm.value)}" /><br>

        <input type="submit" name="submit" class="btn btn-primary" value="Add"/>
        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewBillingPrivateCodeAdjust" class="btn btn-secondary">Cancel</a>
    </form>
</div>
</body>
</html>
