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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Link to Lab Requisition</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${page.requisitionGone}">
        <p role="alert">The selected requisition is no longer available. No changes were saved.
            Close this window and reopen the picker to refresh the list.</p>
        <button type="button" data-on-click="close-window">Close</button>
    </c:when>
    <c:otherwise>
        <form action="${pageContext.request.contextPath}/lab/SaveRequisitionLink" method="post">
            <input type="hidden" name="table" value="${carlos:forHtmlAttribute(page.table)}"/>
            <input type="hidden" name="rptid" value="${carlos:forHtmlAttribute(page.rptid)}"/>
            <p>Requisition Date: <carlos:encode value="${page.requestDate}"/></p>
            <p>
                <label for="linkReqId">Link to Lab Requisition:</label>
                <select name="linkReqId" id="linkReqId">
                    <option value="-1">---</option>
                    <c:forEach items="${page.requisitions}" var="requisition">
                        <option value="${carlos:forHtmlAttribute(requisition.reference())}"${requisition.selected() ? ' selected' : ''}><carlos:encode value="${requisition.label()}"/></option>
                    </c:forEach>
                </select>
            </p>
            <p>
                <input type="submit" value="Link"/>
                <input type="button" value="Cancel" data-on-click="close-window"/>
            </p>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>
