<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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
  One payment of a third-party invoice and how it is divided among the services.
  Model: payment (BillingOnThirdPartyPaymentDetailsViewModel).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>View payment details</title>
    <style>
        th[scope=row] { font-weight: normal; text-align: right; }
    </style>
</head>
<body>

<label>View payment details:</label>
<hr>
<p/>
<table width="100%" border="0">
    <tbody>
    <tr>
        <th>Patient Name</th>
        <th>Invoice #</th>
        <th>Service Code</th>
        <th>Payment</th>
        <th>Discount</th>
        <th>Refund Credit / Overpayment</th>
        <th>Refund / Write off</th>
    </tr>
    <c:forEach var="item" items="${payment.items}">
        <tr align="center">
            <td>${carlos:forHtml(item.patientName)}</td>
            <td>${carlos:forHtml(item.invoiceNo)}</td>
            <td>${carlos:forHtml(item.serviceCode)}</td>
            <td>${carlos:forHtml(item.amounts.paid)}</td>
            <td>${carlos:forHtml(item.amounts.discount)}</td>
            <td>${carlos:forHtml(item.amounts.credit)}</td>
            <td>${carlos:forHtml(item.amounts.refund)}</td>
        </tr>
    </c:forEach>
    </tbody>
</table>
<hr/>
<table width="100%" border="0">
    <tr align="right">
        <th scope="row" width="86%">Date:</th>
        <td><carlos:encode value="${payment.paymentDate}" context="html"/>
        </td>
    </tr>
    <tr align="right">
        <th scope="row" width="86%">Payment type:</th>
        <td><carlos:encode value="${payment.paymentType}" context="html"/>
        </td>
    </tr>
    <tr align="right">
        <th scope="row" width="86%">Payment:</th>
        <td><carlos:encode value="${payment.total.paid}" context="html"/>
        </td>
    </tr>
    <tr align="right">
        <th scope="row" width="86%">Discount:</th>
        <td><carlos:encode value="${payment.total.discount}" context="html"/>
        </td>
    </tr>
    <tr align="right">
        <th scope="row" width="86%">Refund Credit / Overpayment:</th>
        <td><carlos:encode value="${payment.total.credit}" context="html"/>
        </td>
    </tr>
    <tr align="right">
        <th scope="row" width="86%">Refund / Write off:</th>
        <td><carlos:encode value="${payment.total.refund}" context="html"/>
        </td>
    </tr>
</table>
</body>
</html>
