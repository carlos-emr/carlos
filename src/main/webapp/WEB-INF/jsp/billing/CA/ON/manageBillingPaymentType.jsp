<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports manageBillingPaymentType in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    manageBillingPaymentType.jsp (view) - Ontario billing payment type list.
    Shows ${paymentTypeList}.
    @since 2001
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="dtCode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Manage Billing Payment Type</title>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/manageBillingPaymentType.js" defer="defer"/>
</head>
<body>
&nbsp;<h4>Manage Billing Payment Type</h4>

<div class="card card-body bg-body-tertiary">
    <table style="width:80%" id="tblBillType" class="table table-striped"
           data-start="billing.paymentType"
           data-dt-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(dtCode)}.json"
           data-delete-url="${pageContext.request.contextPath}/billing/CA/ON/removePaymentType"
           data-list-url="${pageContext.request.contextPath}/billing/CA/ON/managePaymentType"
           data-msg-response-error="Error happened after getting response!"
           data-msg-delete-success="Successed deleting the payment type!"
           data-msg-delete-failed="Failed to delete the payment type, reason:"
           data-msg-unknown-error="Unknown error happened!">
        <thead>
        <tr>
            <th>Id</th>
            <th>Type</th>
            <th>Operation</th>
            <th></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="paymentType" items="${paymentTypeList}">
            <tr>
                <td><carlos:encode value="${paymentType.id}" context="html"/>
                </td>
                <td><carlos:encode value="${paymentType.paymentType}" context="html"/>
                </td>
                <td>
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/EditBillingPaymentType?id=${carlos:forUriComponent(paymentType.id)}&amp;type=${carlos:forUriComponent(paymentType.paymentType)}">Edit</a>
                </td>
                <td>
                    <a href="#" data-paymentTypeId="<carlos:encode value='${paymentType.id}' context='htmlAttribute'/>"
                       data-on-click="billing.paymentType.remove">Delete</a>
                </td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
    <p>
    <hr/>
    <a class="btn btn-secondary"
       href="${pageContext.request.contextPath}/billing/CA/ON/EditBillingPaymentType">Create
        a new payment type</a>

</div>

</body>
</html>
