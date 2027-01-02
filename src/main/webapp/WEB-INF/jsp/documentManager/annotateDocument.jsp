<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

--%>
<%--
    Document annotation viewer.

    Purpose : Lets a provider mark up a stored PDF and save the result as a NEW document
              in the chart, optionally continuing straight to the fax flow. The received
              document is never modified.

    Renders : Server-produced page images from ManageDocumentShowPage, with an SVG
              overlay per page. No PDF is parsed in the browser and no PDF library is
              loaded, so a crafted inbound fax cannot reach a client-side parser.

    Reached : documentManager/AnnotateDocument (AnnotateDocumentController), which enforces
              _edoc write and circle-of-care before this page renders.

    Posts   : documentManager/SaveAnnotatedDocument as JSON with the CSRF-TOKEN header.
              The csrf-token.jspf include below is required: this page has no non-GET
              <form>, so CSRFGuard's client script would otherwise never populate a token
              and every save would be rejected with an HTML error the user never sees.

    Params  : docId, pageCount, documentTitle, demographicNo (set by the controller)

    @since 2026-09
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="faxAnnotateViewer.title"/></title>
    <carlos:stylesheet href="/css/documentAnnotate.css"/>
    <carlos:script src="/js/documentAnnotate.js" defer="defer"/>
</head>
<body>
<%-- Required: this page's only writes are fetch() POSTs, so the token needs bootstrapping. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<fmt:message key="faxAnnotateViewer.btn.select" var="btnSelectLabel"/>
<fmt:message key="faxAnnotateViewer.btn.highlight" var="btnHighlightLabel"/>
<fmt:message key="faxAnnotateViewer.btn.draw" var="btnDrawLabel"/>
<fmt:message key="faxAnnotateViewer.btn.addText" var="btnAddTextLabel"/>
<fmt:message key="faxAnnotateViewer.btn.addDate" var="btnAddDateLabel"/>
<fmt:message key="faxAnnotateViewer.btn.signature" var="btnSignatureLabel"/>
<fmt:message key="faxAnnotateViewer.label.colour" var="labelColour"/>
<fmt:message key="faxAnnotateViewer.btn.zoomOut" var="btnZoomOutLabel"/>
<fmt:message key="faxAnnotateViewer.btn.zoomIn" var="btnZoomInLabel"/>

<header class="bar">
    <div class="bar-title" title="${carlos:forHtmlAttribute(documentTitle)}">
        <carlos:encode value="${documentTitle}"/>
    </div>

    <div class="group" role="group" aria-label="${carlos:forHtmlAttribute(btnSelectLabel)}">
        <button type="button" class="tool" data-tool="select" aria-pressed="true"
                title="${carlos:forHtmlAttribute(btnSelectLabel)}">
            <carlos:encode value="${btnSelectLabel}"/>
        </button>
        <button type="button" class="tool" data-tool="highlight" aria-pressed="false"
                title="${carlos:forHtmlAttribute(btnHighlightLabel)}">
            <carlos:encode value="${btnHighlightLabel}"/>
        </button>
        <button type="button" class="tool" data-tool="draw" aria-pressed="false"
                title="${carlos:forHtmlAttribute(btnDrawLabel)}">
            <carlos:encode value="${btnDrawLabel}"/>
        </button>
        <button type="button" class="tool" data-tool="text" aria-pressed="false"
                title="${carlos:forHtmlAttribute(btnAddTextLabel)}">
            <carlos:encode value="${btnAddTextLabel}"/>
        </button>
        <button type="button" class="tool" data-tool="date" aria-pressed="false"
                title="${carlos:forHtmlAttribute(btnAddDateLabel)}">
            <carlos:encode value="${btnAddDateLabel}"/>
        </button>
        <button type="button" class="tool" data-tool="signature" aria-pressed="false"
                title="${carlos:forHtmlAttribute(btnSignatureLabel)}">
            <carlos:encode value="${btnSignatureLabel}"/>
        </button>
    </div>

    <div class="group" role="group" aria-label="${carlos:forHtmlAttribute(labelColour)}">
        <button type="button" class="swatch s-yellow" data-color="yellow" aria-pressed="true" aria-label="yellow"></button>
        <button type="button" class="swatch s-green" data-color="green" aria-pressed="false" aria-label="green"></button>
        <button type="button" class="swatch s-blue" data-color="blue" aria-pressed="false" aria-label="blue"></button>
        <button type="button" class="swatch s-pink" data-color="pink" aria-pressed="false" aria-label="pink"></button>
        <button type="button" class="swatch s-red" data-color="red" aria-pressed="false" aria-label="red"></button>
        <button type="button" class="swatch s-black" data-color="black" aria-pressed="false" aria-label="black"></button>
    </div>

    <div class="group">
        <button type="button" id="btnZoomOut" title="${carlos:forHtmlAttribute(btnZoomOutLabel)}">&minus;</button>
        <button type="button" id="btnZoomIn" title="${carlos:forHtmlAttribute(btnZoomInLabel)}">+</button>
    </div>

    <div class="spacer"></div>

    <div class="group">
        <span class="count"><fmt:message key="faxAnnotateViewer.label.marks"/>: <span id="markCount">0</span></span>
        <button type="button" id="btnSave" class="primary" disabled="disabled">
            <fmt:message key="faxAnnotateViewer.btn.saveCopy"/>
        </button>
        <button type="button" id="btnSaveFax" class="primary" disabled="disabled">
            <fmt:message key="faxAnnotateViewer.btn.saveAndFax"/>
        </button>
    </div>
</header>

<div class="notice">
    <fmt:message key="faxAnnotateViewer.notice.newDocument"/>
    <output id="status" class="status"></output>
    <span id="savedLink"></span>
</div>

<fmt:message key="faxAnnotateViewer.label.page" var="annotatepageLabel"/>
<fmt:message key="faxAnnotateViewer.status.saving" var="annotatesaving"/>
<fmt:message key="faxAnnotateViewer.status.savedCopy" var="annotatesaved"/>
<fmt:message key="faxAnnotateViewer.alert.saveFailed" var="annotatesaveFailed"/>
<fmt:message key="faxAnnotateViewer.prompt.text" var="annotatepromptText"/>
<fmt:message key="faxAnnotateViewer.prompt.editText" var="annotatepromptEditText"/>
<fmt:message key="faxAnnotateViewer.label.signatureHere" var="annotatesignatureHere"/>
<fmt:message key="faxAnnotateViewer.link.openSaved" var="annotateopenSaved"/>
<fmt:message key="faxAnnotateViewer.status.pageLoadFailed" var="annotatepageLoadFailed"/>
<fmt:message key="faxAnnotateViewer.status.documentServerBusy" var="annotatedocumentServerBusy"/>
<fmt:message key="faxAnnotateViewer.alert.saveUnconfirmed" var="annotatesaveUnconfirmed"/>

<main id="pages" class="pages" data-tool="select"
      data-context-path="${pageContext.request.contextPath}"
      data-doc-id="${carlos:forHtmlAttribute(docId)}"
      data-source-digest="${carlos:forHtmlAttribute(sourceDigest)}"
      data-page-count="${carlos:forHtmlAttribute(pageCount)}"
      data-demographic-no="${carlos:forHtmlAttribute(demographicNo)}"
      data-i18n-page-label="${carlos:forHtmlAttribute(annotatepageLabel)}"
      data-i18n-saving="${carlos:forHtmlAttribute(annotatesaving)}"
      data-i18n-saved="${carlos:forHtmlAttribute(annotatesaved)}"
      data-i18n-save-failed="${carlos:forHtmlAttribute(annotatesaveFailed)}"
      data-i18n-prompt-text="${carlos:forHtmlAttribute(annotatepromptText)}"
      data-i18n-prompt-edit-text="${carlos:forHtmlAttribute(annotatepromptEditText)}"
      data-i18n-signature-here="${carlos:forHtmlAttribute(annotatesignatureHere)}"
      data-i18n-open-saved="${carlos:forHtmlAttribute(annotateopenSaved)}"
      data-i18n-document-server-busy="${carlos:forHtmlAttribute(annotatedocumentServerBusy)}"
      data-i18n-page-load-failed="${carlos:forHtmlAttribute(annotatepageLoadFailed)}"
      data-i18n-save-unconfirmed="${carlos:forHtmlAttribute(annotatesaveUnconfirmed)}"></main>
</body>
</html>
