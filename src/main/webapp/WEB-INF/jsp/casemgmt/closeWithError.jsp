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
    Displays an unsuccessful chart close/save. A stale-revision POST, or one whose
    encounter date the server could not read (observationDateRejected, issue #4711),
    keeps its submitted note available to copy before reopening the chart.
    A repeated Sign & Save that is not answered as saved says so with formSubmissionMessageKey
    (a global.formSubmission.* key): its first click may have stored the note.
    Request attributes: DateError, formSubmissionMessageKey, noteRevisionConflict, observationDateRejected,
    noteInputRejected and unsavedNoteText.
    @since 2026-10-14 (revision conflict recovery)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="carlos" uri="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>CARLOS</title>
    <carlos:script src="/js/casemgmt/closeWithError.js" defer="defer"/>
</head>
<body>

<h3 style="text-align:center;">
    <c:choose>
        <c:when test="${not empty formSubmissionMessageKey}"><fmt:message key="${formSubmissionMessageKey}"/></c:when>
        <c:when test="${noteRevisionConflict}"><fmt:message key="encounter.noteLockLostError.msg"/></c:when>
        <c:when test="${observationDateRejected and not empty DateError}"><carlos:encode value="${DateError}"/></c:when>
        <c:when test="${observationDateRejected}"><fmt:message key="encounter.observationDateUnreadable.msg"/></c:when>
        <c:when test="${noteInputRejected}"><fmt:message key="encounter.savingNoteError.msg"/></c:when>
        <c:when test="${not empty DateError}"><carlos:encode value="${DateError}"/></c:when>
        <c:otherwise>Your note was not saved as you did not have the exclusive note lock</c:otherwise>
    </c:choose>
</h3>
<c:if test="${noteRevisionConflict or observationDateRejected or noteInputRejected}">
    <label id="unsaved-note-label" for="unsaved-note-text"><fmt:message key="${empty formSubmissionMessageKey ? 'casemanagementEntry.notenotsavedyet' : 'encounter.noteBrowser.encounterNote'}"/></label>
    <textarea id="unsaved-note-text" rows="16" readonly aria-labelledby="unsaved-note-label"
              style="display:block;width:95%;margin:1em auto;">${carlos:forHtml(unsavedNoteText)}</textarea>
</c:if>
</body>
</html>
