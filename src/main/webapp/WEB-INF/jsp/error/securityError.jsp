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
<%@ page session="false" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%--
    Answer 403, not 200. This page is the global result for SecurityException, so
    every authorization failure in the application renders it -- and it used to
    render with the default 200 status. Any client that judges success by status
    then read a REFUSED request as a successful one: the legacy document uploader
    (noswfupload.js) treats anything under 400 as done and printed "Upload
    complete" for an upload the _edoc privilege check had just rejected.

    setStatus rather than sendError, so the styled page below is what the user
    sees instead of the container's default error page.
--%>
<% response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN); %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="error.description"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
</head>
<body>

<h5 id="carlos-permission-denied">Security Exception</h5>

You tried to access a resource with insufficient privileges.
<%-- Set by PageExceptionResolver: the id on the WARN line that records this refusal. --%>
<c:if test="${carlosIncidentId ne null}">
<p id="incident-reference">Reference: <code><carlos:encode value="${carlosIncidentId}" context="html"/></code></p>
</c:if>

<c:forEach var="val" items="${paramValues.type}">
<h5>Object:<carlos:encode value="${val}" context="html"/>
</h5>
</c:forEach>
<%-- Without an incident id a page led here, such as the sheet of the day. These pages ask the roles that the session got
     at login, so a right that an administrator added since then counts only after the next login. --%>
<c:if test="${not empty param.type and empty carlosIncidentId}">
    <p id="changed-rights"><fmt:message key="securityError.changedRights"/>
        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/logoutPage"><fmt:message key="global.btnLogout"/></a></p>
</c:if>
<c:if test="${not empty actionErrors}">
    <div class="action-errors">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>

</body>
</html>