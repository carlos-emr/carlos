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
<%-- The window in which a provider links a laboratory report with its requisition (RequisitionLinkController). --%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Link to Lab Requisition</title>
</head>
<body>
<c:choose>
    <c:when test="${requisitionGone}">
        <p role="alert">The selected requisition is no longer available. No changes were saved.
            Close this window and reopen the picker to refresh the list.</p>
        <button type="button" onclick="window.close();">Close</button>
    </c:when>
    <c:otherwise>
        <form action="${pageContext.request.contextPath}/lab/SaveRequisitionLink" method="post">
            <input type="hidden" name="table" value="<carlos:encode value="${param.table}" context="htmlAttribute"/>"/>
            <input type="hidden" name="rptid" value="<carlos:encode value="${param.rptid}" context="htmlAttribute"/>"/>
            <p>Requisition Date: <fmt:formatDate value="${link.requestDate}" pattern="yyyy-MM-dd HH:mm:ss"/></p>
            <p>
                <label for="linkReqId">Link to Lab Requisition:</label>
                <select name="linkReqId" id="linkReqId">
                    <option value="-1">---</option>
                    <c:forEach items="${requisitions}" var="requisition">
                        <option value="<carlos:encode value="${requisition.reference()}" context="htmlAttribute"/>"
                                ${requisition.table() eq link.requestTable and requisition.number() eq link.requestId ? 'selected' : ''}><carlos:encode value="${requisition.form()} : ${requisition.created()} : ${requisition.patient()}"/></option>
                    </c:forEach>
                </select>
            </p>
            <p>
                <input type="submit" value="Link"/>
                <input type="button" value="Cancel" onclick="window.close();"/>
            </p>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>
