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
    Administration > Search/Edit/Delete Provider Records: what came of a change to a record.

    "page" is a ProviderUpdateViewModel.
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
    <title><fmt:message key="admin.providerupdate.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css">
</head>
<body>
<div style="text-align: center">
    <div style="background-color: #486ebd; color: #FFFFFF; font-family: Helvetica; font-weight: bold">
        <fmt:message key="admin.providerupdate.description"/>
    </div>
    <c:choose>
        <c:when test="${empty page.refusal}">
            <h2>
                <fmt:message key="admin.providerupdate.msgUpdateSuccess"/>
                <a href="${pageContext.request.contextPath}/admin/ViewProviderUpdateProvider?keyword=${carlos:forUriComponent(page.providerNo)}"><carlos:encode value="${page.providerNo}"/></a>
            </h2>
        </c:when>
        <c:otherwise>
            <h1><fmt:message key="${page.refusal.message}"/></h1>
            <p>
                <fmt:message key="admin.providerupdate.msgProviderRange"/> <carlos:encode value="${page.refusal.range.from}"/>
                <fmt:message key="admin.providerupdate.msgTo"/> <carlos:encode value="${page.refusal.range.to}"/>
            </p>
        </c:otherwise>
    </c:choose>
</div>
</body>
</html>
