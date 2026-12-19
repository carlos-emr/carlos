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
    Document Uploader page (scriptlet-free CARLOS MVC view).

    Purpose:
        Provides multi-PDF drag-and-drop and file-picker intake into either Pending Docs
        or Incoming Docs (Fax, Mail, File, Refile) with provider and queue routing.
    Backed by:
        ViewDocumentUploader2Action (request attribute "uploaderViewModel") and
        DocumentIntakeUpload2Action (POST documentManager/documentUpload).
    @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="msgOnlyPdf" key="dms.documentUpload.onlyPdf"/>
<fmt:message var="msgUploadFailed" key="eform.errors.upload.failed"/>
<fmt:message var="msgRemoveLabel" key="REMOVE"/>
<c:set var="vm" value="${requestScope.uploaderViewModel}"/>
<c:set var="isIncoming" value="${vm.uploadDestination() eq 'incomingDocs'}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="inboxmanager.document.title"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/share/css/global.css"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/share/css/OscarStandardLayout.css"/>
    <style>
        body {
            background-color: #f8f9fa;
        }
        .uploader-shell {
            max-width: 820px;
            margin: 1rem auto;
            padding: 1.25rem;
            background: #ffffff;
            border: 1px solid #dee2e6;
            border-radius: 0.5rem;
        }
        #drop-area {
            border: 2px dashed #6c757d;
            border-radius: 0.5rem;
            padding: 1.5rem;
            text-align: center;
            background-color: #f8f9fa;
            cursor: pointer;
            transition: border-color 0.15s ease, background-color 0.15s ease;
        }
        #drop-area.is-dragover {
            border-color: #0d6efd;
            background-color: #e7f1ff;
        }
        #drop-area .drop-icon {
            font-size: 2rem;
            color: #0d6efd;
            margin-bottom: 0.5rem;
        }
        .visually-hidden-input {
            position: absolute;
            width: 1px;
            height: 1px;
            padding: 0;
            margin: -1px;
            overflow: hidden;
            clip: rect(0, 0, 0, 0);
            border: 0;
        }
    </style>
</head>
<body>
<div class="uploader-shell">
    <h1 class="h4 mb-2"><fmt:message key="dms.addDocument.msgManageUploadDocument"/></h1>
    <p class="text-muted small mb-3"><fmt:message key="dms.documentUpload.onlyPdf"/></p>

    <form id="fileupload"
          action="${pageContext.request.contextPath}/documentManager/documentUpload?method=executeUpload"
          method="POST"
          enctype="multipart/form-data">
        <input type="hidden" id="destination" name="destination"
               value="${carlos:forHtmlAttribute(vm.uploadDestination())}"/>
        <input type="hidden" id="destFolder" name="destFolder"
               value="${carlos:forHtmlAttribute(vm.incomingFolder())}"/>
        <input type="hidden" id="provider" name="provider"
               value="${carlos:forHtmlAttribute(vm.selectedProviderNo())}"/>
        <input type="hidden" id="queue" name="queue"
               value="${carlos:forHtmlAttribute(vm.selectedQueueId())}"/>

        <div class="row g-3 mb-3">
            <div class="col-md-4">
                <label for="destinationDrop" class="form-label fw-semibold">
                    <fmt:message key="dms.documentUploader.destination"/>
                </label>
                <select id="destinationDrop" name="destinationDrop" class="form-select form-select-sm">
                    <option value="pendingDocs" <c:if test="${not isIncoming}">selected="selected"</c:if>>
                        <fmt:message key="inboxmanager.document.pendingDocs"/>
                    </option>
                    <option value="incomingDocs" <c:if test="${isIncoming}">selected="selected"</c:if>>
                        <fmt:message key="inboxmanager.document.incomingDocs"/>
                    </option>
                </select>
            </div>

            <div class="col-md-4 <c:if test="${isIncoming}">d-none</c:if>" id="providerDropDiv">
                <label for="providerDrop" class="form-label fw-semibold">
                    <fmt:message key="dms.documentUploader.sendToProvider"/>
                </label>
                <select id="providerDrop" name="providerDrop" class="form-select form-select-sm">
                    <option value="0" <c:if test="${vm.selectedProviderNo() eq '0'}">selected="selected"</c:if>>
                        <fmt:message key="dms.documentUploader.none"/>
                    </option>
                    <c:forEach var="prov" items="${vm.providers()}">
                        <option value="${carlos:forHtmlAttribute(prov.providerNo())}"
                                <c:if test="${prov.providerNo() eq vm.selectedProviderNo()}">selected="selected"</c:if>>
                            <carlos:encode value="${prov.displayName()}" context="html"/>
                        </option>
                    </c:forEach>
                </select>
            </div>

            <div class="col-md-4 <c:if test="${not isIncoming}">d-none</c:if>" id="destFolderDiv">
                <label for="destFolderDrop" class="form-label fw-semibold">
                    <fmt:message key="dms.documentUploader.folder"/>
                </label>
                <select id="destFolderDrop" name="destFolderDrop" class="form-select form-select-sm">
                    <option value="Fax" <c:if test="${vm.incomingFolder() eq 'Fax'}">selected="selected"</c:if>>
                        <fmt:message key="dms.incomingDocs.fax"/>
                    </option>
                    <option value="Mail" <c:if test="${vm.incomingFolder() eq 'Mail'}">selected="selected"</c:if>>
                        <fmt:message key="dms.incomingDocs.mail"/>
                    </option>
                    <option value="File" <c:if test="${vm.incomingFolder() eq 'File'}">selected="selected"</c:if>>
                        <fmt:message key="dms.incomingDocs.file"/>
                    </option>
                    <option value="Refile" <c:if test="${vm.incomingFolder() eq 'Refile'}">selected="selected"</c:if>>
                        <fmt:message key="dms.incomingDocs.refile"/>
                    </option>
                </select>
            </div>

            <div class="col-md-4">
                <label for="queueDrop" class="form-label fw-semibold">
                    <fmt:message key="dms.incomingDocs.queue"/>
                </label>
                <select id="queueDrop" name="queueDrop" class="form-select form-select-sm">
                    <c:forEach var="q" items="${vm.queues()}">
                        <option value="${carlos:forHtmlAttribute(q.queueId())}"
                                <c:if test="${q.queueId() eq vm.selectedQueueId()}">selected="selected"</c:if>>
                            <carlos:encode value="${q.queueName()}" context="html"/>
                        </option>
                    </c:forEach>
                </select>
            </div>
        </div>

        <div class="fileupload-buttonbar d-flex flex-wrap gap-2 mb-3">
            <input type="file" id="fileInput" name="filedata" multiple="multiple"
                   accept=".pdf,application/pdf" class="visually-hidden-input"/>
            <button type="button" id="btnAddFiles" class="btn btn-success btn-sm">
                <i class="fa-solid fa-plus" aria-hidden="true"></i>
                <fmt:message key="global.btnAdd"/>
            </button>
            <button type="button" id="btnUpload" class="btn btn-primary btn-sm">
                <i class="fa-solid fa-upload" aria-hidden="true"></i>
                <fmt:message key="dms.zadddocument.btnUpload"/>
            </button>
            <button type="button" id="btnReset" class="btn btn-secondary btn-sm">
                <i class="fa-solid fa-rotate-left" aria-hidden="true"></i>
                <fmt:message key="global.reset"/>
            </button>
        </div>

        <div id="drop-area" role="button" tabindex="0" class="mb-3">
            <div class="drop-icon">
                <i class="fa-solid fa-cloud-arrow-up" aria-hidden="true"></i>
            </div>
            <div class="small text-muted"><fmt:message key="dms.documentUpload.onlyPdf"/></div>
        </div>

        <div class="progress mb-3" style="height: 1.1rem;">
            <div id="globalProgress" class="progress-bar" role="progressbar"
                 style="width: 0%;" aria-valuenow="0" aria-valuemin="0" aria-valuemax="100">0%</div>
        </div>

        <div class="table-responsive mb-3">
            <table class="table table-sm table-striped align-middle mb-0">
                <tbody id="fileList"></tbody>
            </table>
        </div>

        <ul id="msg" class="list-unstyled text-danger small mb-2" role="alert" aria-live="assertive"></ul>
        <ul id="msgU" class="list-unstyled text-success small mb-0" role="status" aria-live="polite"></ul>
    </form>
</div>

<script>
(function () {
    'use strict';

    var ctx = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
    var uploadEndpoint = ctx + "/documentManager/documentUpload";
    var msgOnlyPdf = "${carlos:forJavaScriptBlock(msgOnlyPdf)}";
    var msgUploadFailed = "${carlos:forJavaScriptBlock(msgUploadFailed)}";
    var msgRemoveLabel = "${carlos:forJavaScriptBlock(msgRemoveLabel)}";

    var destinationDrop = document.getElementById('destinationDrop');
    var providerDrop = document.getElementById('providerDrop');
    var providerDropDiv = document.getElementById('providerDropDiv');
    var queueDrop = document.getElementById('queueDrop');
    var destFolderDrop = document.getElementById('destFolderDrop');
    var destFolderDiv = document.getElementById('destFolderDiv');

    var hiddenDestination = document.getElementById('destination');
    var hiddenDestFolder = document.getElementById('destFolder');
    var hiddenProvider = document.getElementById('provider');
    var hiddenQueue = document.getElementById('queue');

    var fileInput = document.getElementById('fileInput');
    var btnAddFiles = document.getElementById('btnAddFiles');
    var btnUpload = document.getElementById('btnUpload');
    var btnReset = document.getElementById('btnReset');
    var dropArea = document.getElementById('drop-area');
    var fileListBody = document.getElementById('fileList');
    var progressBar = document.getElementById('globalProgress');
    var errorList = document.getElementById('msg');
    var successList = document.getElementById('msgU');

    var queuedFiles = [];
    var uploading = false;

    function syncDestinationVisibility() {
        var isIncoming = destinationDrop.value === 'incomingDocs';
        hiddenDestination.value = destinationDrop.value;
        providerDropDiv.classList.toggle('d-none', isIncoming);
        destFolderDiv.classList.toggle('d-none', !isIncoming);
    }

    function postPreference(params) {
        var xhr = new XMLHttpRequest();
        xhr.open('POST', uploadEndpoint, true);
        xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
        xhr.send(params.toString());
    }

    function appendNotice(listEl, text) {
        var item = document.createElement('li');
        item.textContent = text;
        listEl.appendChild(item);
    }

    function setProgress(percent) {
        var clamped = Math.max(0, Math.min(100, Math.round(percent)));
        progressBar.style.width = clamped + '%';
        progressBar.setAttribute('aria-valuenow', String(clamped));
        progressBar.textContent = clamped + '%';
    }

    function formatSize(bytes) {
        if (!Number.isFinite(bytes) || bytes < 1024) {
            return String(bytes || 0) + ' B';
        }
        if (bytes < 1024 * 1024) {
            return (bytes / 1024).toFixed(1) + ' KB';
        }
        return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
    }

    function renderQueuedFiles() {
        while (fileListBody.firstChild) {
            fileListBody.removeChild(fileListBody.firstChild);
        }
        queuedFiles.forEach(function (file, index) {
            var row = document.createElement('tr');

            var nameCell = document.createElement('td');
            nameCell.textContent = file.name;
            row.appendChild(nameCell);

            var sizeCell = document.createElement('td');
            sizeCell.className = 'text-end text-nowrap text-muted';
            sizeCell.textContent = formatSize(file.size);
            row.appendChild(sizeCell);

            var actionCell = document.createElement('td');
            actionCell.className = 'text-end';
            var removeBtn = document.createElement('button');
            removeBtn.type = 'button';
            removeBtn.className = 'btn btn-sm btn-outline-danger btn-remove';
            removeBtn.setAttribute('aria-label', msgRemoveLabel);
            removeBtn.setAttribute('title', msgRemoveLabel);
            var icon = document.createElement('i');
            icon.className = 'fa-solid fa-trash-can';
            icon.setAttribute('aria-hidden', 'true');
            removeBtn.appendChild(icon);
            removeBtn.addEventListener('click', function () {
                if (uploading) {
                    return;
                }
                queuedFiles.splice(index, 1);
                renderQueuedFiles();
            });
            actionCell.appendChild(removeBtn);
            row.appendChild(actionCell);

            fileListBody.appendChild(row);
        });
    }

    function enqueueFiles(files) {
        if (!files || !files.length) {
            return;
        }
        for (var i = 0; i < files.length; i++) {
            var file = files[i];
            if (!file.name || !/\.pdf$/i.test(file.name)) {
                appendNotice(errorList, (file.name ? file.name + ': ' : '') + msgOnlyPdf);
                continue;
            }
            queuedFiles.push(file);
        }
        renderQueuedFiles();
    }

    function uploadSingleFile(file, index, total) {
        return new Promise(function (resolve) {
            var xhr = new XMLHttpRequest();
            var formData = new FormData();
            formData.append('filedata', file, file.name);
            formData.append('destination', hiddenDestination.value);
            formData.append('destFolder', hiddenDestFolder.value);
            formData.append('provider', hiddenProvider.value);
            formData.append('queue', hiddenQueue.value);

            xhr.open('POST', uploadEndpoint + '?method=executeUpload', true);
            xhr.upload.onprogress = function (event) {
                if (event.lengthComputable && total > 0) {
                    var fraction = (index + (event.loaded / event.total)) / total;
                    setProgress(fraction * 100);
                }
            };
            xhr.onload = function () {
                var parsed = null;
                try {
                    parsed = JSON.parse(xhr.responseText);
                } catch (ignored) {
                    parsed = null;
                }
                if (xhr.status >= 200 && xhr.status < 300 && Array.isArray(parsed) && parsed.length === 1) {
                    var item = parsed[0];
                    if (item && item.error) {
                        appendNotice(errorList, String(item.error));
                        resolve(false);
                        return;
                    }
                    if (item && item.name) {
                        appendNotice(successList, String(item.name) + ' (' + formatSize(Number(item.size)) + ')');
                        resolve(true);
                        return;
                    }
                }
                if (Array.isArray(parsed) && parsed.length > 0 && parsed[0] && parsed[0].error) {
                    appendNotice(errorList, String(parsed[0].error));
                } else {
                    appendNotice(errorList, file.name + ': ' + msgUploadFailed);
                }
                resolve(false);
            };
            xhr.onerror = function () {
                appendNotice(errorList, file.name + ': ' + msgUploadFailed);
                resolve(false);
            };
            xhr.send(formData);
        });
    }

    function runSequentialUpload() {
        if (uploading || queuedFiles.length === 0) {
            return;
        }
        uploading = true;
        btnUpload.disabled = true;
        btnReset.disabled = true;
        btnAddFiles.disabled = true;
        setProgress(0);

        var batch = queuedFiles.slice();
        var total = batch.length;
        var failedFiles = [];

        function next(idx) {
            if (idx >= total) {
                queuedFiles = failedFiles;
                renderQueuedFiles();
                setProgress(100);
                uploading = false;
                btnUpload.disabled = false;
                btnReset.disabled = false;
                btnAddFiles.disabled = false;
                fileInput.value = '';
                return;
            }
            uploadSingleFile(batch[idx], idx, total).then(function (ok) {
                if (!ok) {
                    failedFiles.push(batch[idx]);
                }
                setProgress(((idx + 1) / total) * 100);
                next(idx + 1);
            });
        }

        next(0);
    }

    destinationDrop.addEventListener('change', function () {
        syncDestinationVisibility();
        var params = new URLSearchParams();
        params.append('method', 'setUploadDestination');
        params.append('destination', hiddenDestination.value);
        postPreference(params);
    });

    providerDrop.addEventListener('change', function () {
        hiddenProvider.value = providerDrop.value;
    });

    queueDrop.addEventListener('change', function () {
        hiddenQueue.value = queueDrop.value;
    });

    destFolderDrop.addEventListener('change', function () {
        hiddenDestFolder.value = destFolderDrop.value;
        var params = new URLSearchParams();
        params.append('method', 'setUploadIncomingDocumentFolder');
        params.append('destFolder', hiddenDestFolder.value);
        postPreference(params);
    });

    btnAddFiles.addEventListener('click', function () {
        fileInput.click();
    });

    dropArea.addEventListener('click', function () {
        fileInput.click();
    });

    dropArea.addEventListener('keydown', function (event) {
        if (event.key === 'Enter' || event.key === ' ') {
            event.preventDefault();
            fileInput.click();
        }
    });

    dropArea.addEventListener('dragover', function (event) {
        event.preventDefault();
        dropArea.classList.add('is-dragover');
    });

    dropArea.addEventListener('dragleave', function () {
        dropArea.classList.remove('is-dragover');
    });

    dropArea.addEventListener('drop', function (event) {
        event.preventDefault();
        dropArea.classList.remove('is-dragover');
        if (!uploading && event.dataTransfer && event.dataTransfer.files) {
            enqueueFiles(event.dataTransfer.files);
        }
    });

    fileInput.addEventListener('change', function () {
        if (!uploading) {
            enqueueFiles(fileInput.files);
        }
    });

    btnUpload.addEventListener('click', runSequentialUpload);

    btnReset.addEventListener('click', function () {
        if (uploading) {
            return;
        }
        queuedFiles = [];
        fileInput.value = '';
        renderQueuedFiles();
        setProgress(0);
        while (errorList.firstChild) {
            errorList.removeChild(errorList.firstChild);
        }
        while (successList.firstChild) {
            successList.removeChild(successList.firstChild);
        }
    });

    if (queueDrop.options.length > 0 && queueDrop.value) {
        hiddenQueue.value = queueDrop.value;
    }
    syncDestinationVisibility();
})();
</script>
</body>
</html>
