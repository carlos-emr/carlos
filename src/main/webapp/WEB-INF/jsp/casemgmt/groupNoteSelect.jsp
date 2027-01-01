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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Group Note - Select Clients</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/groupNoteSelect.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${groupNoteUnsaved}">
        <h4>In order to use this page, you must first save this note and then click on edit for this note then click on group icon to select client members of this group. Please try again.</h4>
        <input type="button" data-on-click="casemgmt.closeWindow" value="Close Window"/>
    </c:when>
    <c:otherwise>
        <c:if test="${not empty groupNoteCurrentMembers}">
            <h5>Current Group Links to this Note</h5>
            <table border="1" width="80%">
                <tr><th>Name</th><th>Anonymous</th></tr>
                <c:forEach var="member" items="${groupNoteCurrentMembers}">
                    <tr>
                        <td><carlos:encode value="${member.name()}"/><c:if test="${member.earlierVersion()}"> (<fmt:message key="encounter.groupNote.earlierVersion.label"/>)</c:if></td>
                        <td><carlos:encode value="${member.anonymous()}"/></td>
                    </tr>
                </c:forEach>
            </table>
        </c:if>
        <h5>Select clients for group note</h5>
        <p><fmt:message key="encounter.groupNote.selectHint.msg"/></p>
        <form action="${pageContext.request.contextPath}/casemgmt/SaveGroupNoteSelection" method="post"
              data-on-submit="casemgmt.confirmGroupNote"
              data-has-current="${not empty groupNoteCurrentMembers ? 'true' : 'false'}"
              data-confirm-message="This will replace all previously associated clients for this group note.">
            <c:if test="${not empty groupNoteContext}">
                <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(groupNoteContext)}"/>
            </c:if>
            <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(groupNotePatient)}"/>
            <input type="hidden" name="programId" value="${carlos:forHtmlAttribute(groupNoteProgram)}"/>
            <input type="hidden" name="noteId" value="${carlos:forHtmlAttribute(groupNoteId)}"/>
            <table>
                <c:forEach var="member" items="${groupNoteMembers}">
                    <tr>
                        <td><input type="checkbox" id="groupClient${carlos:forHtmlAttribute(member.id())}" name="group_client_id" value="${carlos:forHtmlAttribute(member.id())}"/></td>
                        <td><label for="groupClient${carlos:forHtmlAttribute(member.id())}"><carlos:encode value="${member.name()}"/></label></td>
                    </tr>
                </c:forEach>
            </table>
            <input type="button" value="cancel" data-on-click="casemgmt.closeWindow"/>
            <input type="submit" value="Enter note into selected clients"/>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>
