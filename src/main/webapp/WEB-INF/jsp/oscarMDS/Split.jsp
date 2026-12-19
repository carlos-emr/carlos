<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%--
    Stored Document Split Viewer (scriptlet-free CARLOS MVC view).

    Purpose:
        Displays source document pages via bounded image loading and allows providers
        to assemble, rotate, reorder, zoom, and save a new split PDF document.
    Backed by:
        ViewSplit2Action (request attribute "splitViewModel") and
        StoredDocumentPageMutation2Action (POST documentManager/SplitDocument).
    @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${requestScope.splitViewModel}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="inboxmanager.document.split"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/jquery/jquery-ui.theme-1.14.2.min.css"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/share/css/sorter.css"/>
    <script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
    <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script>
        var ctx = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
    </script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script src="${pageContext.request.contextPath}/share/javascript/sorter.js"></script>
    <script src="${pageContext.request.contextPath}/js/documentImageLoader.js"></script>
</head>
<body>
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<input type="hidden" id="document_no" name="document" value="${carlos:forHtmlAttribute(vm.documentId())}"/>
<input type="hidden" id="splitSourceRevision" name="sourceRevision" value="${carlos:forHtmlAttribute(vm.splitSourceRevision())}"/>
<input type="hidden" id="queueID" name="queueID" value="${carlos:forHtmlAttribute(vm.queueID())}"/>
<input type="hidden" id="demoName" name="demoName" value="${carlos:forHtmlAttribute(vm.demoName())}"/>

<div id="mastercontainer">
    <div id="buildercontainer">
        <h2 class="split-pane-heading">Selected Pages for New Document</h2>
        <c:if test="${empty vm.splitSourceRevision()}">
            <p role="alert" class="split-source-warning"><fmt:message key="documentMutation.sourceUnavailable"/></p>
        </c:if>
        <div id="builderContainerWindow">
            <ul id="builder"></ul>
        </div>
        <div id="pickertoolscontainer">
            <ul id="pickertools">
                <li id="tool_add" role="button" tabindex="0">
                    <svg class="split-tool-icon" viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">
                        <path fill="currentColor" d="M8 2a.75.75 0 0 1 .75.75v4.5h4.5a.75.75 0 0 1 0 1.5h-4.5v4.5a.75.75 0 0 1-1.5 0v-4.5h-4.5a.75.75 0 0 1 0-1.5h4.5v-4.5A.75.75 0 0 1 8 2z"/>
                    </svg>
                    <span>Add</span>
                </li>
                <li id="tool_remove" role="button" tabindex="0">
                    <svg class="split-tool-icon" viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">
                        <path fill="currentColor" d="M2.75 7.25h10.5a.75.75 0 0 1 0 1.5H2.75a.75.75 0 0 1 0-1.5z"/>
                    </svg>
                    <span>Remove</span>
                </li>
                <li id="tool_rotate" role="button" tabindex="0">
                    <svg class="split-tool-icon" viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">
                        <path fill="currentColor" d="M13.5 2.5v4h-4l1.55-1.55A4.5 4.5 0 1 0 12.4 9h1.52A6 6 0 1 1 12.1 3.9L13.5 2.5z"/>
                    </svg>
                    <span>Rotate 90&deg;</span>
                </li>
                <li id="tool_savecontinue" role="button" tabindex="0">
                    <svg class="split-tool-icon" viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">
                        <path fill="currentColor" d="M2.5 2A1.5 1.5 0 0 0 1 3.5v9A1.5 1.5 0 0 0 2.5 14h11a1.5 1.5 0 0 0 1.5-1.5V5.12a1.5 1.5 0 0 0-.44-1.06l-1.62-1.62A1.5 1.5 0 0 0 11.88 2H2.5zm1.5 1.5h6v3H4v-3zm0 5.5h8v3.5H4V9z"/>
                    </svg>
                    <span>Save &amp; Extract</span>
                </li>
                <li id="tool_done" role="button" tabindex="0">
                    <svg class="split-tool-icon" viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" focusable="false">
                        <path fill="currentColor" d="M13.78 4.22a.75.75 0 0 1 0 1.06l-7.25 7.25a.75.75 0 0 1-1.06 0L2.22 9.28a.75.75 0 1 1 1.06-1.06L6 10.94l6.72-6.72a.75.75 0 0 1 1.06 0z"/>
                    </svg>
                    <span>Close</span>
                </li>
            </ul>
        </div>
    </div>

    <div id="pickercontainer">
        <h2 class="split-pane-heading">Source Document Pages</h2>
        <div id="pickercontainerWindow">
            <ul id="picker">
                <c:if test="${vm.pageCount() > 0}">
                    <c:forEach var="pageIdx" begin="1" end="${vm.pageCount()}">
                        <li>
                            <img class="page"
                                 alt="Document page ${pageIdx}"
                                 data-document-image-src="${pageContext.request.contextPath}/documentManager/ManageDocument?method=viewDocPage&amp;doc_no=${carlos:forUriComponent(vm.documentId())}&amp;curPage=${pageIdx}"/>
                        </li>
                    </c:forEach>
                </c:if>
            </ul>
        </div>
    </div>
</div>
</body>
</html>
