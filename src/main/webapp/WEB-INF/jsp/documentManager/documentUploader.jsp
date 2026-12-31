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
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <title><fmt:message key="inboxmanager.document.title"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/global.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/OscarStandardLayout.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/fontawesome-all.min.css"/>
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
          enctype="multipart/form-data">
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

<script>
(function () {
    "use strict";

    var contextPath = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
    var MSG_ONLY_PDF = "${carlos:forJavaScriptBlock(msgOnlyPdf)}";
    var MSG_UPLOAD_FAILED = "${carlos:forJavaScriptBlock(msgUploadFailed)}";
    var MSG_UPLOADED = "${carlos:forJavaScriptBlock(msgUploaded)}";
    var MSG_REMOVE = "${carlos:forJavaScriptBlock(msgRemove)}";
    var MSG_FILE_ERROR = "${carlos:forJavaScriptBlock(msgFileError)}";
    var MSG_CHOICE_NOT_SAVED = "${carlos:forJavaScriptBlock(msgChoiceNotSaved)}";

    var destinationDrop = document.getElementById("destinationDrop");
    var providerDrop = document.getElementById("providerDrop");
    var folderSelect = document.getElementById("carlos-upload-folder-select");
    var queueSelect = document.getElementById("carlos-upload-queue-select");
    var providerGroup = document.getElementById("carlos-upload-provider-group");
    var folderGroup = document.getElementById("carlos-upload-folder-group");

    var destinationInput = document.getElementById("destination");
    var destFolderInput = document.getElementById("destFolder");
    var providerInput = document.getElementById("provider");
    var queueInput = document.getElementById("queue");

    var dropArea = document.getElementById("drop-area");
    var fileInput = document.getElementById("fileInput");
    var fileList = document.getElementById("fileList");
    var btnAddFiles = document.getElementById("btnAddFiles");
    var btnUpload = document.getElementById("btnUpload");
    var btnReset = document.getElementById("btnReset");
    var globalProgress = document.getElementById("globalProgress");
    var msgEl = document.getElementById("msg");
    var msgUEl = document.getElementById("msgU");
    var form = document.getElementById("fileupload");

    var queuedFiles = [];

    function syncDestinationGroups() {
        var isIncoming = destinationDrop.value === "incomingDocs";
        providerGroup.style.display = isIncoming ? "none" : "";
        folderGroup.style.display = isIncoming ? "" : "none";
    }

    // The choice holds for this page in any case. Only the next one opens without it if it could not be stored.
    function postPreference(address, body) {
        var xhr = new XMLHttpRequest();
        xhr.open("POST", contextPath + address, true);
        xhr.onloadend = function () {
            if (xhr.status !== 204) {
                msgEl.textContent = MSG_CHOICE_NOT_SAVED;
            } else if (msgEl.textContent === MSG_CHOICE_NOT_SAVED) {
                msgEl.textContent = "";
            }
        };
        xhr.setRequestHeader("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        xhr.send(body);
    }

    function setProgress(percent) {
        var clamped = Math.max(0, Math.min(100, Math.round(percent)));
        globalProgress.style.width = clamped + "%";
        globalProgress.setAttribute("aria-valuenow", String(clamped));
        globalProgress.textContent = clamped + "%";
    }

    function renderFileList() {
        while (fileList.firstChild) {
            fileList.removeChild(fileList.firstChild);
        }
        queuedFiles.forEach(function (entry, index) {
            var tr = document.createElement("tr");

            var infoCell = document.createElement("td");
            infoCell.className = "align-middle";
            infoCell.textContent = entry.file.name + (entry.statusText ? " — " + entry.statusText : "");
            tr.appendChild(infoCell);

            var actionCell = document.createElement("td");
            actionCell.className = "text-end align-middle";

            var removeBtn = document.createElement("button");
            removeBtn.type = "button";
            removeBtn.className = "btn btn-sm btn-outline-danger btn-remove";
            removeBtn.title = MSG_REMOVE;
            removeBtn.setAttribute("aria-label", MSG_REMOVE);

            var icon = document.createElement("i");
            icon.className = "fa-solid fa-trash-can";
            icon.setAttribute("aria-hidden", "true");
            removeBtn.appendChild(icon);

            removeBtn.addEventListener("click", function () {
                queuedFiles.splice(index, 1);
                renderFileList();
            });

            actionCell.appendChild(removeBtn);
            tr.appendChild(actionCell);
            fileList.appendChild(tr);
        });
    }

    function enqueueFiles(files) {
        msgEl.textContent = "";
        for (var i = 0; i < files.length; i++) {
            var f = files[i];
            if (!f || !/\.pdf$/i.test(f.name || "")) {
                msgEl.textContent = MSG_ONLY_PDF;
                continue;
            }
            queuedFiles.push({ file: f, statusText: "", uploaded: false, tried: false });
        }
        renderFileList();
    }

    function isDone(entry) {
        return entry.uploaded || entry.tried;
    }

    function showUploadProgress() {
        setProgress(queuedFiles.length ? (queuedFiles.filter(isDone).length / queuedFiles.length) * 100 : 0);
    }

    // Rows can be removed or added while a file is being sent, so the next file is looked up in the list as it
    // is now. A position in the list would skip a waiting file as soon as a row before it is removed.
    function uploadNext() {
        var entry = queuedFiles.find(function (candidate) { return !isDone(candidate); });
        if (!entry) {
            btnUpload.disabled = false;
            showUploadProgress();
            return;
        }
        entry.tried = true;
        var formData = new FormData();
        formData.append("filedata", entry.file);
        formData.append("destination", destinationInput.value);
        formData.append("destFolder", destFolderInput.value);
        formData.append("provider", providerInput.value);
        formData.append("queue", queueInput.value);

        var xhr = new XMLHttpRequest();
        xhr.open("POST", form.action, true);
        xhr.onreadystatechange = function () {
            if (xhr.readyState !== 4) {
                return;
            }
            var item = null;
            try {
                var parsed = JSON.parse(xhr.responseText);
                item = Array.isArray(parsed) && parsed.length === 1 ? parsed[0] : null;
            } catch (_err) {
                // Not an answer of the upload, such as an error page: reported as a failed upload below.
            }
            if (item && item.error) {
                // A refusal gives its reason in the same form with any status, such as 403 for a queue without access.
                entry.statusText = MSG_FILE_ERROR + ": " + String(item.error);
                msgEl.textContent = String(item.error);
            } else if (item && xhr.status >= 200 && xhr.status < 300) {
                entry.uploaded = true;
                entry.statusText = MSG_UPLOADED + " (" + String(item.name || entry.file.name) + ")";
                msgUEl.textContent = String(item.name || entry.file.name);
                if (item.warning) {
                    entry.statusText += ". " + String(item.warning);
                    msgEl.textContent = String(item.warning);
                }
            } else {
                entry.statusText = MSG_UPLOAD_FAILED;
                msgEl.textContent = MSG_UPLOAD_FAILED;
            }
            showUploadProgress();
            renderFileList();
            uploadNext();
        };
        xhr.send(formData);
    }

    destinationDrop.addEventListener("change", function () {
        destinationInput.value = destinationDrop.value;
        syncDestinationGroups();
        postPreference("/documentManager/SaveUploadDestination", "destination=" + encodeURIComponent(destinationDrop.value));
    });

    folderSelect.addEventListener("change", function () {
        destFolderInput.value = folderSelect.value;
        postPreference("/documentManager/SaveUploadIncomingFolder", "destFolder=" + encodeURIComponent(folderSelect.value));
    });

    providerDrop.addEventListener("change", function () {
        providerInput.value = providerDrop.value;
    });

    queueSelect.addEventListener("change", function () {
        queueInput.value = queueSelect.value;
    });

    fileInput.addEventListener("change", function () {
        if (fileInput.files && fileInput.files.length > 0) {
            enqueueFiles(fileInput.files);
            fileInput.value = "";
        }
    });

    dropArea.addEventListener("dragover", function (event) {
        event.preventDefault();
        dropArea.classList.add("drag-over");
    });
    dropArea.addEventListener("dragleave", function () {
        dropArea.classList.remove("drag-over");
    });
    dropArea.addEventListener("drop", function (event) {
        event.preventDefault();
        dropArea.classList.remove("drag-over");
        if (event.dataTransfer && event.dataTransfer.files) {
            enqueueFiles(event.dataTransfer.files);
        }
    });

    if (btnAddFiles) {
        btnAddFiles.addEventListener("click", function () {
            fileInput.click();
        });
    }

    btnUpload.addEventListener("click", function () {
        if (queuedFiles.length === 0) {
            return;
        }
        msgEl.textContent = "";
        msgUEl.textContent = "";
        btnUpload.disabled = true;
        setProgress(0);
        queuedFiles.forEach(function (entry) { entry.tried = false; });
        uploadNext();
    });

    btnReset.addEventListener("click", function () {
        queuedFiles = [];
        fileInput.value = "";
        msgEl.textContent = "";
        msgUEl.textContent = "";
        setProgress(0);
        renderFileList();
    });

    syncDestinationGroups();
})();
</script>
</body>
</html>
