<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="utf-8">
    <title><fmt:message key="prevention.dhir.submission.title"/></title>
</head>
<body>
<main>
    <h1><fmt:message key="prevention.dhir.submission.title"/></h1>
    <c:choose>
        <c:when test="${requestScope.dhirRetry}">
            <p><fmt:message key="prevention.dhir.submission.retry"/></p>
        </c:when>
        <c:when test="${requestScope.dhirRejected}">
            <p><fmt:message key="prevention.dhir.submission.rejected"/></p>
        </c:when>
        <c:when test="${requestScope.dhirNotSent}">
            <p><fmt:message key="prevention.dhir.submission.notSent"/></p>
        </c:when>
        <c:when test="${requestScope.dhirPending and requestScope.dhirSubmitted}">
            <p><fmt:message key="prevention.dhir.submission.acceptedPending"/></p>
        </c:when>
        <c:when test="${requestScope.dhirPending}">
            <p><fmt:message key="prevention.dhir.submission.unknown"/></p>
        </c:when>
        <c:when test="${requestScope.dhirSubmitted}">
            <p><fmt:message key="prevention.dhir.submission.submitted"/></p>
        </c:when>
        <c:otherwise>
            <p><fmt:message key="prevention.dhir.submission.unconfirmed"/></p>
        </c:otherwise>
    </c:choose>
    <button type="button" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
</main>
</body>
</html>
