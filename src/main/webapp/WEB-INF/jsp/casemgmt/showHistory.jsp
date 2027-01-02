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
    Renders note revision history and issue history in the case-management
    history popup. ChartNoteHistoryController supplies title, demoName, history,
    and the optional current flags used to identify removed revisions.

    When history is empty, the page displays a localized explanation instead of
    leaving the popup body blank.

    @since 2026-08-13
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title>Note History</title>
</head>
<body>
    <%-- Both headings carry stored text: the issue-history title is built from the issue
         catalogue's descriptions and demoName from the patient's first and last name. Neither
         is markup, so both go through the null-safe HTML encoder like the note text below. --%>
    <h3 style="text-align: center;">${carlos:forHtmlContent(page.title)}</h3>
    <h3 style="text-align: center;">${carlos:forHtmlContent(page.demoName)}</h3>
    <c:if test="${empty page.entries}">
        <p style="text-align: center;"><fmt:message key="casemgmt.showHistory.msgNoHistory"/></p>
    </c:if>
    <c:forEach var="entry" items="${page.entries}">
        <div style="width: 99%; background-color: #EFEFEF; font-size: 12px; border-left: thin groove #000000; border-bottom: thin groove #000000; border-right: thin groove #000000;">
            <div>
                <p>
                ${carlos:forHtmlContentWithBreaks(entry.noteText)}
                </p>
            </div>
            <div style="color: #0000FF;">
                <c:if test="${entry.removed}">
                    <div style="color: #FF0000;">REMOVED</div>
                </c:if>
                <c:if test="${entry.archived}">
                    <div style="color: #336633;">ARCHIVED</div>
                </c:if>

                Documentation Date: <carlos:encode value="${entry.observationDate}"/><br />

                <c:choose>
                    <c:when test="${entry.signed}">
                        Signed by <carlos:encode value="${entry.signingProviderName}"/>
                    </c:when>
                    <c:otherwise>
                        <fmt:message key="casemgmt.showHistory.recordedProvider"/>:
                        <carlos:encode value="${entry.recordedProviderName}"/>
                    </c:otherwise>
                </c:choose>

                <br /><fmt:message key="casemgmt.showHistory.nativeRevisionTime"/>:
                <carlos:encode value="${entry.updateDate}"/>
            </div>
            <%-- In-place edits retain earlier versions in history, not separate note rows.
                 Only expand the latest row: older rows may contain cumulative copies.
                 Keep that stored prose intact and encoded. The metadata above describes
                 this saved row; do not invent dates or authors for embedded versions. --%>
            <c:if test="${entry.hasStoredHistory}">
                <details class="note-text-history" open>
                    <summary><fmt:message key="casemgmt.showHistory.textHistory"/></summary>
                    <div class="note-text-history-content">${carlos:forHtmlContentWithBreaks(entry.historyText)}</div>
                </details>
            </c:if>
        </div>
    </c:forEach>
</body>
</html>
