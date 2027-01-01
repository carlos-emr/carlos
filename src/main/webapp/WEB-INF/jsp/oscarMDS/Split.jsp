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
--%>
<%--
  Document Split & Reorder Workspace View (oscarMDS/Split.jsp).
  Renders target (left) and source (right) document page panes around a central vertical toolbar.
  @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <title>Split Document</title>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/share/css/sorter.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/documentImageLoader.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <carlos:script src="/share/javascript/sorter.js" defer="defer"/>
</head>
<body class="carlos-split-body">
<fmt:message key="oscarMDS.split.selectPage" var="selectPageLabel"/>
<fmt:message key="oscarMDS.split.unsavedPages" var="unsavedPagesLabel"/>
<div id="carlos-split-workspace"
     data-context-path="${pageContext.request.contextPath}"
     data-document-id="${carlos:forHtmlAttribute(splitViewModel.documentId())}"
     data-queue-id="${carlos:forHtmlAttribute(splitViewModel.queueID())}"
     data-patient-name="${carlos:forHtmlAttribute(splitViewModel.demoName())}"
     data-select-page-label="${carlos:forHtmlAttribute(selectPageLabel)}"
     data-unsaved-pages-label="${carlos:forHtmlAttribute(unsavedPagesLabel)}">
    <form id="splitCsrfForm" style="display:none;" aria-hidden="true">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
    </form>
    <input type="hidden" id="splitSourceRevision" value="${carlos:forHtmlAttribute(splitViewModel.splitSourceRevision())}"/>

    <section id="carlos-split-target-pane" aria-label="Target document">
        <div class="carlos-split-pane-header">
            <h2 class="carlos-split-pane-title">New Document Pages</h2>
            <p class="carlos-split-pane-hint">Drop or add pages here, then reorder or rotate before saving.</p>
        </div>
        <div id="carlos-split-target-viewport">
            <ul id="builder" class="carlos-split-list" aria-live="polite"
                data-empty-message="Drag pages here or select pages on the right and click Add."></ul>
        </div>
    </section>

    <aside id="carlos-split-toolbar" aria-label="Split controls">
        <div id="carlos-split-toolbar-list" role="toolbar" aria-label="Page actions">
            <button type="button" id="tool_add" class="carlos-split-btn">
                <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                    <path d="M11.354 1.646a.5.5 0 0 1 0 .708L5.707 8l5.647 5.646a.5.5 0 0 1-.708.708l-6-6a.5.5 0 0 1 0-.708l6-6a.5.5 0 0 1 .708 0"/>
                </svg>
                <span><fmt:message key="global.btnAdd"/></span>
            </button>
            <button type="button" id="tool_remove" class="carlos-split-btn">
                <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                    <path d="M4.646 1.646a.5.5 0 0 1 .708 0l6 6a.5.5 0 0 1 0 .708l-6 6a.5.5 0 0 1-.708-.708L10.293 8 4.646 2.354a.5.5 0 0 1 0-.708"/>
                </svg>
                <span><fmt:message key="REMOVE"/></span>
            </button>
            <button type="button" id="tool_rotate" class="carlos-split-btn">
                <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                    <path fill-rule="evenodd" d="M8 3a5 5 0 1 0 4.546 2.914.5.5 0 0 1 .908-.417A6 6 0 1 1 8 2z"/>
                    <path d="M8 4.466V.534a.25.25 0 0 1 .41-.192l2.36 1.966c.12.1.12.284 0 .384L8.41 4.658A.25.25 0 0 1 8 4.466"/>
                </svg>
                <span>Rotate</span>
            </button>
            <button type="button" id="tool_savecontinue" class="carlos-split-btn carlos-split-btn-primary">
                <svg aria-hidden="true" viewBox="0 0 16 16" width="16" height="16" fill="currentColor">
                    <path d="M2 1a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V2a1 1 0 0 0-1-1H9.5a1 1 0 0 0-1 1v7.293l2.646-2.647a.5.5 0 0 1 .708.708l-3.5 3.5a.5.5 0 0 1-.708 0l-3.5-3.5a.5.5 0 1 1 .708-.708L7.5 9.293V2a2 2 0 0 1 2-2H14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H2a2 2 0 0 1-2-2V2a2 2 0 0 1 2-2h2.5a.5.5 0 0 1 0 1z"/>
                </svg>
                <span><fmt:message key="global.btnSave"/> &amp; <fmt:message key="global.btnContinue"/></span>
            </button>
            <button type="button" id="carlos-split-close" class="carlos-split-btn">
                <fmt:message key="global.btnClose"/>
            </button>
            <button type="button" id="carlos-split-cancel-wait" class="carlos-split-btn" hidden></button>
        </div>
        <div id="carlos-split-status" class="carlos-split-status" role="status" aria-live="polite"></div>
    </aside>

    <section id="carlos-split-source-pane" aria-label="Source document">
        <div class="carlos-split-pane-header">
            <h2 class="carlos-split-pane-title">Source Document</h2>
            <p class="carlos-split-pane-hint">Click pages to select, drag to reorder or move, or use the controls.</p>
        </div>
        <div id="carlos-split-source-viewport">
            <c:if test="${empty splitViewModel.splitSourceRevision()}">
                <div class="carlos-split-error" role="alert">
                    <fmt:message key="documentMutation.sourceUnavailable"/>
                </div>
            </c:if>
            <ul id="picker" class="carlos-split-list">
                <c:if test="${splitViewModel.pageCount() gt 0}">
                    <c:forEach begin="1" end="${splitViewModel.pageCount()}" varStatus="pageStatus">
                        <li class="carlos-split-page-item">
                            <div rotate="0">
                                <span class="num">${pageStatus.index}</span>
                                <img class="page" alt="Page ${pageStatus.index}"
                                     data-document-image-src="${pageContext.request.contextPath}/documentManager/ManageDocumentViewPage?doc_no=${carlos:forUriComponent(splitViewModel.documentId())}&amp;curPage=${pageStatus.index}"/>
                            </div>
                        </li>
                    </c:forEach>
                </c:if>
            </ul>
        </div>
    </section>
</div>
</body>
</html>
