<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/css/casemgmt.css" type="text/css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/windowActions.js" defer="defer"/>
    <title>Note History</title>
</head>
<body bgcolor="#eeeeff">
<br>
<b>Archived Note Update History</b>
<br>
<br>
Client name:
<I><c:choose>
    <c:when test="${not empty requestScope.demoName}"><carlos:encode value="${requestScope.demoName}"/></c:when>
    <c:otherwise><carlos:encode value="${param.demoName}"/></c:otherwise>
</c:choose></I>
<br>
&nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; Age:
<I><c:choose>
    <c:when test="${not empty requestScope.demoName}"><carlos:encode value="${requestScope.demoAge}"/></c:when>
    <c:otherwise><carlos:encode value="${param.demoAge}"/></c:otherwise>
</c:choose></I>
<br>
&nbsp; &nbsp; &nbsp; &nbsp; &nbsp; &nbsp; DOB:
<I><c:choose>
    <c:when test="${not empty requestScope.demoName}"><carlos:encode value="${requestScope.demoDOB}"/></c:when>
    <c:otherwise><carlos:encode value="${param.demoDOB}"/></c:otherwise>
</c:choose></I>
<br>
<br>

<input type="button" value=" Close This Page " data-on-click="casemgmt.closeWindow">
<br>
<table width="400" border="0">
    <tr>
        <td class="fieldValue">
            <textarea name="caseNote_history" cols="107" rows="29" wrap="soft"><carlos:encode value="${requestScope.caseNote_history}"/></textarea>
        </td>
    </tr>
</table>
</body>
</html>
