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
    Renders the notes for a case-management issue in both the encounter sidebar
    and the full CPP panel grid. CppBoxController primarily supplies Notes,
    NoteExts, issueIds, addUrl, identUrl, and cppIssue; request parameters supply
    the issue code, title, command, demographic, appointment, and panel colour.

    The issue heading and permission-aware add control always remain available.
    When Notes is empty, the list displays a localized explanation instead of an
    empty panel body.

    @since 2026-08-13
--%>




<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${not empty cppBox.titleKey}">
    <fmt:message key="${cppBox.titleKey}" var="cppTitle"/>
</c:if>
<div class="nav-menu-heading" style="background-color:#${carlos:forCssString(cppBox.headerColor)}">
<div class="nav-menu-add-button">
<h3>
<c:choose>
    <c:when test="${cppBox.canAdd}">
        <a href="#" title="Add Item"
           data-cpp-action="edit"
           data-title="${carlos:forHtmlAttribute(cppTitle)}"
           data-note-id=""
           data-editors="0"
           data-date=""
           data-revision=""
           data-note=""
           data-url="${carlos:forHtmlAttribute(cppBox.addUrl)}0"
           data-cmd="${carlos:forHtmlAttribute(cppBox.cmd)}"
           data-ident-url="${carlos:forHtmlAttribute(cppBox.identUrl)}"
           data-note-issues="${carlos:forHtmlAttribute(cppBox.cppIssue)}"
           data-note-exts=""
           data-demo-no="${carlos:forHtmlAttribute(cppBox.demographicNo)}">+</a>
    </c:when>
    <c:otherwise>&nbsp;</c:otherwise>
</c:choose>
</h3>
</div>
<div class="nav-menu-title">
<h3>
    <a href="#"
       data-cpp-action="history"
       data-demo-no="${carlos:forHtmlAttribute(cppBox.demographicNo)}"
       data-issue-ids="${carlos:forHtmlAttribute(cppBox.issueIds)}"><carlos:encode value="${cppTitle}"/></a>
</h3>
</div>
</div>
<div style="clear:both;" class="topBox-notes">
<ul>
<%-- A section without notes stays blank. It gets the same empty row the navbar modules print
     (LeftNavBarDisplay.jsp), so an empty section keeps the spacing of its neighbours; it carries
     no placeholder sentence. --%>
<c:if test="${empty cppBox.notes}"><li>&nbsp;</li></c:if>
<c:forEach var="note" items="${cppBox.notes}">
    <input type="hidden" id="${carlos:forHtmlAttribute(cppBox.cmd)}${carlos:forHtmlAttribute(note.id)}" value="${carlos:forHtmlAttribute(note.index)}"/>
    <li class="cpp" style="${note.evenRow ? 'background-color: #F3F3F3;' : ''}">
        <span id="spanListNote${carlos:forHtmlAttribute(note.id)}">
            <a class="${cppBox.compactBox ? 'links' : 'topLinks'}"
               title="Rev:${carlos:forHtmlAttribute(note.revision)} - ${carlos:forHtmlAttribute(note.updateDate)}&#10;${carlos:forHtmlAttribute(note.rawNote)}"
               id="listNote${carlos:forHtmlAttribute(note.id)}"
               href="#"
               data-cpp-action="edit"
               data-title="${carlos:forHtmlAttribute(cppTitle)}"
               data-note-id="${carlos:forHtmlAttribute(note.id)}"
               data-editors="${carlos:forHtmlAttribute(note.editors)}"
               data-date="${carlos:forHtmlAttribute(note.observationDate)}"
               data-revision="${carlos:forHtmlAttribute(note.revision)}"
               data-note="${carlos:forHtmlAttribute(note.editNoteText)}"
               data-url="${carlos:forHtmlAttribute(cppBox.addUrl)}${carlos:forHtmlAttribute(note.id)}"
               data-cmd="${carlos:forHtmlAttribute(cppBox.cmd)}"
               data-ident-url="${carlos:forHtmlAttribute(cppBox.identUrl)}"
               data-note-issues="${carlos:forHtmlAttribute(note.noteIssues)}"
               data-note-exts="${carlos:forHtmlAttribute(note.noteExts)}"
               data-demo-no="${carlos:forHtmlAttribute(cppBox.demographicNo)}"><c:choose><c:when test="${note.singleLine}"><carlos:encode value="${note.displayText}"/></c:when><c:otherwise>${carlos:forHtmlContentWithBreaks(note.displayText)}</c:otherwise></c:choose></a>
        </span>
    </li>
</c:forEach>
</ul>
</div>
<input type="hidden" id="${carlos:forHtmlAttribute(cppBox.cmd)}num" value="${carlos:forHtmlAttribute(cppBox.numNotes)}">
<input type="hidden" id="${carlos:forHtmlAttribute(cppBox.cmd)}threshold" value="0">
