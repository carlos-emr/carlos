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

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.fixRolesOnNotes.title"/></title>
</head>
<body>

<h2><fmt:message key="admin.fixRolesOnNotes.heading"/></h2>

<ul>
    <li><fmt:message key="admin.fixRolesOnNotes.item.one"/></li>
    <li><fmt:message key="admin.fixRolesOnNotes.item.two"/></li>
    <li><fmt:message key="admin.fixRolesOnNotes.item.three"/></li>
</ul>

<c:choose>
    <c:when test="${fixed}">
        <h2><fmt:message key="admin.fixRolesOnNotes.fixed"/></h2>
    </c:when>
    <c:otherwise>
        <form action="${pageContext.request.contextPath}/admin/FixRolesOnNotesRun" method="post">
            <fmt:message key="admin.fixRolesOnNotes.chooseRole"/> <select name="role_to">
            <c:forEach var="role" items="${roles}">
                <option value="<carlos:encode value='${role.id}' context="htmlAttribute"/>"><carlos:encode value='${role.name}'/></option>
            </c:forEach>
            </select>
            <input type="submit" value="<fmt:message key='admin.fixRolesOnNotes.run'/>"/>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>
