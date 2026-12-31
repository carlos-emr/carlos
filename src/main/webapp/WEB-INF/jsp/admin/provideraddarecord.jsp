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

--%>
<%--
    Administration > Add a Provider Record: why the provider may not have the number. Nothing was stored.

    "page" is a ProviderNumberRefusal.
--%>
<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.provideraddrecord.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css">
</head>
<body>
<div style="text-align: center">
    <div style="background-color: #486ebd; color: #FFFFFF; font-family: Helvetica; font-weight: bold">
        <fmt:message key="admin.provideraddrecord.description"/>
    </div>
    <h1><fmt:message key="${page.message}"/></h1>
    <c:if test="${not empty page.detail}">
        <h2><fmt:message key="${page.detail}"/></h2>
    </c:if>
    <c:if test="${not empty page.range}">
        <p>
            <fmt:message key="admin.providerupdate.msgProviderRange"/> <carlos:encode value="${page.range.from}"/>
            <fmt:message key="admin.providerupdate.msgTo"/> <carlos:encode value="${page.range.to}"/>
        </p>
    </c:if>
</div>
</body>
</html>
