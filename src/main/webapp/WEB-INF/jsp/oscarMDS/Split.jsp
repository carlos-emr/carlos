<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; version 3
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

  SPDX-License-Identifier: GPL-3.0-or-later

  Purpose: Scriptlet-free PDF split and page-rotation workspace backed by ViewSplit2Action.
  @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <title>Split Document</title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-ui.theme-1.14.2.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/sorter.css"/>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-compat.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script>
        var ctx = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
    </script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/sorter.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/documentImageLoader.js"></script>
</head>
<body>
<fmt:message key="oscarMDS.split.selectPage" var="selectPageLabel"/>
<fmt:message key="oscarMDS.split.unsavedPages" var="unsavedPagesLabel"/>
<main id="carlos-split-workspace"
      data-document-id="${carlos:forHtmlAttribute(splitViewModel.documentId())}"
      data-queue-id="${carlos:forHtmlAttribute(splitViewModel.queueID())}"
      data-patient-name="${carlos:forHtmlAttribute(splitViewModel.demoName())}"
      data-select-page-label="${carlos:forHtmlAttribute(selectPageLabel)}"
      data-unsaved-pages-label="${carlos:forHtmlAttribute(unsavedPagesLabel)}">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
    <input type="hidden" id="splitSourceRevision" value="${carlos:forHtmlAttribute(splitViewModel.splitSourceRevision())}"/>

    <c:if test="${empty splitViewModel.splitSourceRevision()}">
        <p role="alert" class="carlos-split-alert"><fmt:message key="documentMutation.sourceUnavailable"/></p>
    </c:if>

    <section id="carlos-split-target-pane" aria-label="New Document Pages">
        <header class="carlos-split-pane-header">
            <h2>New Document Pages</h2>
        </header>
        <div id="carlos-split-target-viewport">
            <ul id="builder"></ul>
        </div>
        <div id="carlos-split-toolbar">
            <ul id="carlos-split-toolbar-list">
                <li>
                    <button type="button" id="tool_add">
                        <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                            <path d="M8 2a.75.75 0 0 1 .75.75v4.5h4.5a.75.75 0 0 1 0 1.5h-4.5v4.5a.75.75 0 0 1-1.5 0v-4.5h-4.5a.75.75 0 0 1 0-1.5h4.5v-4.5A.75.75 0 0 1 8 2z"/>
                        </svg>
                        <span><fmt:message key="global.btnAdd"/></span>
                    </button>
                </li>
                <li>
                    <button type="button" id="tool_remove">
                        <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                            <path d="M2.75 7.25h10.5a.75.75 0 0 1 0 1.5H2.75a.75.75 0 0 1 0-1.5z"/>
                        </svg>
                        <span><fmt:message key="REMOVE"/></span>
                    </button>
                </li>
                <li>
                    <button type="button" id="tool_rotate">
                        <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                            <path d="M8 2.5a5.5 5.5 0 1 0 5.3 7 .75.75 0 1 1 1.44.4A7 7 0 1 1 8 1v1.5zm1.5-2 3.5 2.5-3.5 2.5V.5z"/>
                        </svg>
                        <span>Rotate</span>
                    </button>
                </li>
                <li>
                    <button type="button" id="tool_savecontinue">
                        <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                            <path d="M2 2.5A1.5 1.5 0 0 1 3.5 1h7.38a1.5 1.5 0 0 1 1.06.44l2.12 2.12a1.5 1.5 0 0 1 .44 1.06v8.88A1.5 1.5 0 0 1 13 15H3.5A1.5 1.5 0 0 1 2 13.5v-11zM4.5 2.5v3h5v-3h-5zm0 6v5h7v-5h-7z"/>
                        </svg>
                        <span><fmt:message key="global.btnSave"/> &amp; <fmt:message key="global.btnContinue"/></span>
                    </button>
                </li>
                <li>
                    <button type="button" id="carlos-split-close">
                        <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                            <path d="M3.72 3.72a.75.75 0 0 1 1.06 0L8 6.94l3.22-3.22a.75.75 0 1 1 1.06 1.06L9.06 8l3.22 3.22a.75.75 0 1 1-1.06 1.06L8 9.06l-3.22 3.22a.75.75 0 1 1-1.06-1.06L6.94 8 3.72 4.78a.75.75 0 0 1 0-1.06z"/>
                        </svg>
                        <span><fmt:message key="global.btnClose"/></span>
                    </button>
                </li>
            </ul>
        </div>
    </section>

    <section id="carlos-split-source-pane" aria-label="Source Document Pages">
        <header class="carlos-split-pane-header">
            <h2>Source Document Pages</h2>
        </header>
        <div id="carlos-split-source-viewport">
            <ul id="picker">
                <c:if test="${splitViewModel.pageCount() gt 0}">
                    <c:forEach var="pageIdx" begin="1" end="${splitViewModel.pageCount()}">
                        <li>
                            <img class="page"
                                 alt="Page ${pageIdx}"
                                 data-document-image-src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/documentManager/ManageDocument?method=viewDocPage&amp;doc_no=${carlos:forHtmlAttribute(carlos:forUriComponent(splitViewModel.documentId()))}&amp;curPage=${pageIdx}"/>
                        </li>
                    </c:forEach>
                </c:if>
            </ul>
        </div>
    </section>
</main>
</body>
</html>
