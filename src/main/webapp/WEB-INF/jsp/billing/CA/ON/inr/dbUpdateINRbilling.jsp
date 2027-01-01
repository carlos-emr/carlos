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
    dbUpdateINRbilling.jsp (WEB-INF view)

    The page after a change of an INR row (InrBillingController).
    Renders success/failure confirmation and closes the popup.

    Request Attributes:
    - errorCode (String): validation error messages (empty = no error)
    - inraction (String): the action performed ("update" or "delete")
    - billinginr_no (String): the billing record number

    @since 2026-04-05
--%>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/inr/dbUpdateINRbilling.js" defer="defer"/>
    <title>UPDATE A BILLING RECORD</title>
</head>
<body>
<div data-start="billing.inrUpdateResult"></div>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">UPDATE A BILLING RECORD</font></th>
        </tr>
    </table>
    <c:choose>
        <c:when test="${empty errorCode}">
            <div data-start="billing.inrUpdateResult.close"></div>
        </c:when>
        <c:otherwise>
            <div style="white-space: pre-line"><carlos:encode value="${errorCode}" context="html"/></div>
            <input type="button" value="Change" data-on-click="go-back">
        </c:otherwise>
    </c:choose>
    <p><carlos:encode value="${inraction}" context="html"/> Bill number <carlos:encode value="${billinginr_no}" context="html"/></p>
    <hr width="90%"/>
    <form><input type="button" value="Close this window" data-on-click="close-window"></form>
</center>
</body>
</html>
