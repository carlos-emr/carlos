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
<!doctype html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <title>DHIR submission</title>
</head>
<body>
<main>
    <h1>DHIR submission</h1>
    <c:choose>
        <c:when test="${requestScope.dhirRetry}">
            <p>The submission could not be recorded. Nothing was sent. Return to the review and try again.</p>
        </c:when>
        <c:when test="${requestScope.dhirRejected}">
            <p>The registry rejected the submission. Correct the immunization details and start a new review.</p>
        </c:when>
        <c:when test="${requestScope.dhirPending and requestScope.dhirSubmitted}">
            <p>The registry accepted this request. Ask the administrator to reconcile the local record. Do not resubmit.</p>
        </c:when>
        <c:when test="${requestScope.dhirPending}">
            <p>The registry outcome is unknown. Ask the administrator to reconcile the pending request before resubmitting.</p>
        </c:when>
        <c:when test="${requestScope.dhirSubmitted}">
            <p>Sent for review. You can find the reference number in the prevention summary.</p>
        </c:when>
        <c:otherwise>
            <p>Submission could not be confirmed. Check the prevention summary before trying again.</p>
        </c:otherwise>
    </c:choose>
    <button type="button" onclick="window.close()">Close</button>
</main>
</body>
</html>
