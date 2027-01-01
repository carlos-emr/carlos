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
    dbAddFluBilling.jsp (WEB-INF view)

    View fragment for FluBillingAddController.
    Renders success/failure confirmation and closes the popup.

    Request attributes:
    - billSaved (Boolean): true if billing was saved successfully

    @since 2026-04-05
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
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>ADD A BILLING RECORD</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/dbAddFluBilling.js" defer="defer"/>
    <style>
        .flu-billing-header {
            width: 90%;
            margin: 0 auto;
            border: 0;
        }
        .flu-billing-header td {
            background-color: #486ebd;
            color: #ffffff;
            font-family: Helvetica, Arial, sans-serif;
        }
    </style>
</head>
<body>
<div class="align-center" data-start="billing.fluBillingResult" data-saved="${billSaved eq true ? 'true' : 'false'}">
    <table class="cell-spacing-0 cell-padding-0 flu-billing-header" role="presentation">
        <tr>
            <td class="heading-cell">ADD A BILLING RECORD</td>
        </tr>
    </table>
    <c:choose>
        <c:when test="${billSaved eq true}">
            <h1>Successful Addition of a billing Record.</h1>
        </c:when>
        <c:otherwise>
            <h1>Sorry, addition has failed.</h1>
        </c:otherwise>
    </c:choose>
    <hr style="width:90%">
    <button type="button" data-on-click="close-window">Close this window</button>
</div>
</body>
</html>
