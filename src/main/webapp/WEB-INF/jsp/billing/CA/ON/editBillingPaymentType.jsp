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
  Purpose: Supports editBillingPaymentType in the Ontario billing workflow.
  Expected request model data includes: paymentTypeModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN" "http://www.w3.org/TR/html4/loose.dtd">
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <title><carlos:encode value='${paymentTypeModel.title}' context='html'/>
    </title>
    <style type="text/css">
        body {
            font-size: 18px;
            font-family: Verdana;
        }
    </style>
    <carlos:script src="/billing/CA/ON/payment-type-csrf.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/editBillingPaymentType.js" defer="defer"/>
</head>

<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<table width="100%">
    <tbody>
    <tr bgcolor="#CCCCFF">
        <th><carlos:encode value='${paymentTypeModel.title}' context='html'/>
        </th>
    </tr>
    </tbody>
</table>
<p/>
<p/>

<center>
    <input id="paymentType" name="paymentType" type="text"
           value="<carlos:encode value='${paymentTypeModel.type}' context="htmlAttribute"/>" placeholder="Please input a new payment type"
           size="38"/>
    <c:choose>
        <c:when test="${paymentTypeModel.modify}">
            <input name="save" type="button" data-on-click="billing.editPaymentType.save" value="save"/>
        </c:when>
        <c:otherwise>
            <input name="create" type="button" data-on-click="billing.editPaymentType.create"
                   value="create"/>
        </c:otherwise>
    </c:choose>
    <input name="back" type="button" data-on-click="go-back" value="back"/>
</center>
<div id="editPaymentTypeConfig" hidden
     data-id="<carlos:encode value='${paymentTypeModel.id}' context='htmlAttribute'/>"
     data-old-type="<carlos:encode value='${paymentTypeModel.type}' context='htmlAttribute'/>"
     data-create-url="${pageContext.request.contextPath}/billing/CA/ON/createPaymentType"
     data-update-url="${pageContext.request.contextPath}/billing/CA/ON/updatePaymentType"></div>
</body>
</html>
