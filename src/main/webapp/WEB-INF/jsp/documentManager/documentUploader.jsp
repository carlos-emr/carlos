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

  Purpose: Scriptlet-free PDF document intake uploader backed by DocumentUploaderController.
  @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="dms.documentUpload.onlyPdf" var="msgOnlyPdf"/>
<fmt:message key="eform.errors.upload.failed" var="msgUploadFailed"/>
<fmt:message key="REMOVE" var="msgRemove"/>
<fmt:message key="dms.documentUploader.fileError" var="msgFileError"/>
<fmt:message key="dms.documentUploader.uploaded" var="msgUploaded"/>
<fmt:message key="dms.documentUploader.selectPdfs" var="msgSelectPdfs"/>
<fmt:message key="dms.documentUploader.choiceNotSaved" var="msgChoiceNotSaved"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <title><fmt:message key="inboxmanager.document.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:script src="/js/documentManager/documentUploader.js" defer="defer"/>
    <style>
        #drop-area {
            border: 2px dashed #6c757d;
            border-radius: 6px;
            padding: 28px 16px;
            text-align: center;
            background-color: #f8f9fa;
            transition: background-color 0.15s ease, border-color 0.15s ease;
        }
        #drop-area.drag-over {
            border-color: #0d6efd;
            background-color: #e7f1ff;
        }
    </style>
</head>
<body class="p-3">
<div class="container-fluid">
    <h1 class="h4 mb-3"><fmt:message key="inboxmanager.document.title"/></h1>

    <form id="fileupload"
          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/documentManager/documentUpload"
          method="POST"
          enctype="multipart/form-data"
          data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
          data-msg-only-pdf="${carlos:forHtmlAttribute(msgOnlyPdf)}"
          data-msg-upload-failed="${carlos:forHtmlAttribute(msgUploadFailed)}"
          data-msg-uploaded="${carlos:forHtmlAttribute(msgUploaded)}"
          data-msg-remove="${carlos:forHtmlAttribute(msgRemove)}"
          data-msg-file-error="${carlos:forHtmlAttribute(msgFileError)}"
          data-msg-choice-not-saved="${carlos:forHtmlAttribute(msgChoiceNotSaved)}">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <input type="hidden" id="destination" name="destination" value="${carlos:forHtmlAttribute(uploaderViewModel.uploadDestination())}"/>
        <input type="hidden" id="destFolder" name="destFolder" value="${carlos:forHtmlAttribute(uploaderViewModel.incomingFolder())}"/>
        <input type="hidden" id="provider" name="provider" value="${carlos:forHtmlAttribute(uploaderViewModel.selectedProviderNo())}"/>
        <input type="hidden" id="queue" name="queue" value="${carlos:forHtmlAttribute(uploaderViewModel.selectedQueueId())}"/>

        <div class="row g-3 mb-3">
            <div class="col-md-4">
                <label for="destinationDrop" class="form-label"><fmt:message key="dms.documentUploader.destination"/></label>
                <select id="destinationDrop" name="destinationDrop" class="form-select">
                    <option value="pendingDocs" <c:if test="${uploaderViewModel.uploadDestination() eq 'pendingDocs'}">selected="selected"</c:if>><fmt:message key="inboxmanager.document.pendingDocs"/></option>
                    <option value="incomingDocs" <c:if test="${uploaderViewModel.uploadDestination() eq 'incomingDocs'}">selected="selected"</c:if>><fmt:message key="inboxmanager.document.incomingDocs"/></option>
                </select>
            </div>

            <div class="col-md-4" id="carlos-upload-provider-group">
                <label for="providerDrop" class="form-label"><fmt:message key="dms.documentUploader.sendToProvider"/></label>
                <select id="providerDrop" name="providerDrop" class="form-select">
                    <option value="0" <c:if test="${uploaderViewModel.selectedProviderNo() eq '0'}">selected="selected"</c:if>><fmt:message key="dms.documentUploader.none"/></option>
                    <c:forEach var="prov" items="${uploaderViewModel.providers()}">
                        <option value="${carlos:forHtmlAttribute(prov.providerNo())}"
                                <c:if test="${uploaderViewModel.selectedProviderNo() eq prov.providerNo()}">selected="selected"</c:if>><carlos:encode value="${prov.displayName()}"/></option>
                    </c:forEach>
                </select>
            </div>

            <div class="col-md-4" id="carlos-upload-folder-group">
                <label for="carlos-upload-folder-select" class="form-label"><fmt:message key="dms.documentUploader.folder"/></label>
                <select id="carlos-upload-folder-select" name="incomingFolderSelect" class="form-select">
                    <option value="Fax" <c:if test="${uploaderViewModel.incomingFolder() eq 'Fax'}">selected="selected"</c:if>><fmt:message key="dms.incomingDocs.fax"/></option>
                    <option value="Mail" <c:if test="${uploaderViewModel.incomingFolder() eq 'Mail'}">selected="selected"</c:if>><fmt:message key="dms.incomingDocs.mail"/></option>
                    <option value="File" <c:if test="${uploaderViewModel.incomingFolder() eq 'File'}">selected="selected"</c:if>><fmt:message key="dms.incomingDocs.file"/></option>
                    <option value="Refile" <c:if test="${uploaderViewModel.incomingFolder() eq 'Refile'}">selected="selected"</c:if>><fmt:message key="dms.incomingDocs.refile"/></option>
                </select>
            </div>

            <div class="col-md-4">
                <label for="carlos-upload-queue-select" class="form-label"><fmt:message key="dms.incomingDocs.queue"/></label>
                <select id="carlos-upload-queue-select" name="queueSelect" class="form-select">
                    <c:forEach var="q" items="${uploaderViewModel.queues()}">
                        <option value="${carlos:forHtmlAttribute(q.queueId())}"
                                <c:if test="${uploaderViewModel.selectedQueueId() eq q.queueId()}">selected="selected"</c:if>><carlos:encode value="${q.queueName()}"/></option>
                    </c:forEach>
                </select>
            </div>
        </div>

        <div id="drop-area" class="mb-3">
            <i class="fa-solid fa-cloud-arrow-up fa-2x text-secondary mb-2" aria-hidden="true"></i>
            <p id="drop-hint" class="mb-2"><fmt:message key="dms.documentUploader.dropHint"/></p>
            <input type="file" id="fileInput" name="filedata" multiple="multiple" accept=".pdf,application/pdf" class="form-control"
                   aria-label="${carlos:forHtmlAttribute(msgSelectPdfs)}" aria-describedby="drop-hint"/>
        </div>

        <div class="fileupload-buttonbar d-flex gap-2 mb-3">
            <button type="button" id="btnAddFiles" class="btn btn-outline-primary">
                <i class="fa-solid fa-plus me-1" aria-hidden="true"></i><fmt:message key="inboxmanager.document.addMultipleDocuments"/>
            </button>
            <button type="button" id="btnUpload" class="btn btn-primary">
                <i class="fa-solid fa-upload me-1" aria-hidden="true"></i><fmt:message key="dms.zadddocument.btnUpload"/>
            </button>
            <button type="button" id="btnReset" class="btn btn-outline-secondary">
                <i class="fa-solid fa-rotate-left me-1" aria-hidden="true"></i><fmt:message key="global.reset"/>
            </button>
        </div>

        <div class="progress mb-3" style="height: 20px;">
            <div id="globalProgress" class="progress-bar" role="progressbar" style="width: 0%;" aria-valuenow="0" aria-valuemin="0" aria-valuemax="100">0%</div>
        </div>

        <div id="msg" class="text-danger mb-2" role="alert"></div>
        <div id="msgU" class="text-success mb-2" role="status"></div>

        <table class="table table-sm mb-0"><tbody id="fileList"></tbody></table>
    </form>
</div>
</body>
</html>
