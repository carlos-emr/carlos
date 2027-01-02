/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: derived from documentUploader.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    "use strict";

    var form = document.getElementById("fileupload");
    if (!form) {
        return;
    }

    var dataset = form.dataset;
    var contextPath = dataset.contextPath || "";
    var MSG_ONLY_PDF = dataset.msgOnlyPdf || "";
    var MSG_UPLOAD_FAILED = dataset.msgUploadFailed || "";
    var MSG_UPLOADED = dataset.msgUploaded || "";
    var MSG_REMOVE = dataset.msgRemove || "";
    var MSG_FILE_ERROR = dataset.msgFileError || "";
    var MSG_CHOICE_NOT_SAVED = dataset.msgChoiceNotSaved || "";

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
