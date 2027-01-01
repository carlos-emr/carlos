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
    dbINRbilling.jsp (WEB-INF view)

    Renders success/failure confirmation and closes the popup.

    Request Attributes:
    - billSaved (Boolean): true if the billing record was saved successfully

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
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/inr/dbINRbilling.js" defer="defer"/>
    <title>ADD A BILLING RECORD</title>
</head>
<body>
<div data-start="billing.inrCreateResult"></div>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">ADD A BILLING RECORD</font></th>
        </tr>
    </table>
    <c:choose>
        <c:when test="${billSaved}">
            <p><h1>Successful Addition of a billing Record.</h1></p>
            <div data-start="billing.inrCreateResult.saved"></div>
        </c:when>
        <c:otherwise>
            <p><h1>Sorry, addition has failed.</h1></p>
        </c:otherwise>
    </c:choose>
    <p></p>
    <hr width="90%"/>
    <form><input type="button" value="Close this window" data-on-click="close-window"></form>
</center>
</body>
</html>
