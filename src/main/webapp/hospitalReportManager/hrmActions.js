/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
(function (global) {
    "use strict";

    var PARSE_ERROR_WARNING =
        "The server reply could not be read and the change may have been saved. "
        + "Refresh the report and inbox before trying again.";
    var DEFAULT_ERROR_MESSAGE = "Unable to complete the request. Please refresh and try again.";
    var DEFAULT_TOO_LONG_MESSAGE = "Description is too long (maximum 255 characters).";
    var MRP_ROUTED_NOTICE = "Routed to MRP; refresh the report to see updated provider assignments.";

    var descriptionAttempts = global.__carlosHrmDescriptionAttempts || {};
    global.__carlosHrmDescriptionAttempts = descriptionAttempts;

    function getContextPath() {
        return typeof global.contextpath === "string" ? global.contextpath : "";
    }

    function modifyUrl() {
        return getContextPath() + "/hospitalReportManager/Modify";
    }

    function byId(id) {
        return global.document ? global.document.getElementById(id) : null;
    }

    function setStatusText(elementId, text) {
        var el = byId(elementId);
        if (el) {
            el.textContent = text == null ? "" : String(text);
        }
    }

    function extractAjaxErrorMessage(jqXHR, textStatus) {
        if (textStatus === "parsererror" && jqXHR && jqXHR.status >= 200 && jqXHR.status < 300) {
            return PARSE_ERROR_WARNING;
        }
        if (jqXHR && jqXHR.responseJSON && typeof jqXHR.responseJSON.message === "string"
                && jqXHR.responseJSON.message.trim() !== "") {
            return jqXHR.responseJSON.message;
        }
        if (jqXHR && typeof jqXHR.responseText === "string" && jqXHR.responseText.trim() !== "") {
            try {
                var parsed = JSON.parse(jqXHR.responseText);
                if (parsed && typeof parsed.message === "string" && parsed.message.trim() !== "") {
                    return parsed.message;
                }
            } catch (ignored) {
                // Keep generic failure text when response is not JSON.
            }
        }
        return DEFAULT_ERROR_MESSAGE;
    }

    function postModify(payload, onSuccess, onError) {
        global.jQuery.ajax({
            type: "POST",
            url: modifyUrl(),
            data: payload,
            dataType: "json",
            headers: {
                "X-Requested-With": "XMLHttpRequest"
            },
            success: function (result) {
                if (onSuccess) {
                    onSuccess(result);
                }
            },
            error: function (jqXHR, textStatus) {
                var message = extractAjaxErrorMessage(jqXHR, textStatus);
                if (onError) {
                    onError(message, jqXHR, textStatus);
                }
            }
        });
    }

    function isInboxhubTarget(win) {
        try {
            if (!win || win.closed) {
                return false;
            }
            if (typeof win.dropAcknowledgedInboxhubItem === "function") {
                return true;
            }
            return Boolean(win.document && win.document.getElementById("inboxSearchForm"));
        } catch (ignored) {
            return false;
        }
    }

    function collectReachableWindows() {
        var targets = [];
        var candidates = [];
        candidates.push(global);
        try {
            if (global.parent && global.parent !== global) {
                candidates.push(global.parent);
            }
        } catch (ignored) {
            // Cross-origin parent ignored.
        }
        try {
            if (global.opener && global.opener !== global) {
                candidates.push(global.opener);
            }
        } catch (ignored) {
            // Cross-origin or COOP-severed opener ignored.
        }
        for (var i = 0; i < candidates.length; i++) {
            var candidate = candidates[i];
            try {
                if (candidate && !candidate.closed && targets.indexOf(candidate) === -1) {
                    // Touch document to confirm same-origin access.
                    void candidate.document;
                    targets.push(candidate);
                }
            } catch (ignored) {
                // Ignore inaccessible window references.
            }
        }
        return targets;
    }

    function notifyInboxAfterSignOffChange(reportId, isSign, clearedCount) {
        var targets = collectReachableWindows();
        var segmentId = String(reportId);

        // When revoking from a popup/frame attached to an older cached Inboxhub that lacks
        // refreshInboxhubAfterHrmRevoke, reload that Inboxhub directly instead of posting
        // an unrecognized BroadcastChannel message that its older listener would misread.
        if (!isSign) {
            for (var c = 0; c < targets.length; c++) {
                var candidate = targets[c];
                if (candidate !== global && isInboxhubTarget(candidate)
                        && typeof candidate.refreshInboxhubAfterHrmRevoke !== "function") {
                    try {
                        candidate.location.reload();
                    } catch (ignored) {
                        // Best-effort reload for cached Inboxhub host.
                    }
                    return;
                }
            }
        }

        var broadcastSent = false;
        if (typeof global.BroadcastChannel === "function") {
            try {
                var channel = new global.BroadcastChannel("inboxhub-refresh");
                var message;
                if (isSign) {
                    message = {
                        action: "refresh",
                        segmentID: segmentId,
                        labType: "HRM"
                    };
                    if (typeof clearedCount === "number") {
                        message.clearedCount = clearedCount;
                    }
                } else {
                    message = {
                        action: "hrm-revoked",
                        segmentID: segmentId,
                        labType: "HRM"
                    };
                }
                channel.postMessage(message);
                if (typeof channel.close === "function") {
                    channel.close();
                }
                broadcastSent = true;
            } catch (ignored) {
                broadcastSent = false;
            }
        }

        for (var i = 0; i < targets.length; i++) {
            var target = targets[i];
            if (isInboxhubTarget(target)) {
                if (!broadcastSent) {
                    try {
                        if (isSign) {
                            var handled = typeof target.dropAcknowledgedInboxhubItem === "function"
                                    ? target.dropAcknowledgedInboxhubItem(segmentId, "HRM", clearedCount)
                                    : false;
                            if (!handled && typeof target.fetchInboxhubData === "function") {
                                target.fetchInboxhubData();
                            }
                        } else if (typeof target.refreshInboxhubAfterHrmRevoke === "function") {
                            target.refreshInboxhubAfterHrmRevoke();
                        } else {
                            target.location.reload();
                        }
                    } catch (ignored) {
                        // Best-effort fallback notification.
                    }
                }
            } else {
                try {
                    if (typeof target.refreshCategoryList === "function") {
                        target.refreshCategoryList();
                    }
                } catch (ignored) {
                    // Best-effort legacy inbox sidebar refresh.
                }
            }
        }
    }

    function applyPostSignOffWindowLifecycle(reportId) {
        try {
            if (global.frameElement) {
                var framedCard = typeof global.frameElement.closest === "function"
                        ? global.frameElement.closest(".document-card.card")
                        : null;
                if (framedCard) {
                    framedCard.style.display = "none";
                }
                return;
            }
        } catch (ignored) {
            // Cross-origin frameElement access ignored.
        }

        var rootCard = byId("hrmdoc_" + reportId);
        if (!rootCard) {
            return;
        }
        if (rootCard.getAttribute("data-inbox-window") === "true") {
            if (typeof global.close === "function") {
                global.close();
            }
        } else if (rootCard.getAttribute("data-inbox-inline") === "true") {
            rootCard.style.display = "none";
        }
    }

    function clearElement(el) {
        while (el.firstChild) {
            el.removeChild(el.firstChild);
        }
    }

    global.toggleButtonBar = function (show, reportId) {
        var disabled = !show;
        var ids = [
            "msgBtn_" + reportId,
            "mainTickler_" + reportId,
            "mainEchart_" + reportId,
            "mainMaster_" + reportId,
            "mainApptHistory_" + reportId
        ];
        for (var i = 0; i < ids.length; i++) {
            var btn = byId(ids[i]);
            if (btn) {
                btn.disabled = disabled;
            }
        }
    };

    global.updateHrmProviderAssignments = function (reportId, providers) {
        var container = byId("assignedProviders" + reportId);
        if (!container || !global.document) {
            return;
        }
        clearElement(container);

        if (!Array.isArray(providers) || providers.length === 0) {
            var emptyDiv = global.document.createElement("div");
            emptyDiv.appendChild(global.document.createTextNode("No providers currently assigned"));
            container.appendChild(emptyDiv);
            return;
        }

        for (var i = 0; i < providers.length; i++) {
            var entry = providers[i];
            if (!entry) {
                continue;
            }
            var row = global.document.createElement("div");
            row.appendChild(global.document.createTextNode(entry.name == null ? "" : String(entry.name)));

            if (entry.signedOff) {
                row.appendChild(global.document.createTextNode(" "));
                var abbr = global.document.createElement("abbr");
                var ts = entry.signedOffTimestamp == null ? "" : String(entry.signedOffTimestamp);
                abbr.title = ts;
                abbr.textContent = ts ? "(Signed-Off " + ts + ")" : "(Signed-Off)";
                row.appendChild(abbr);
            }

            row.appendChild(global.document.createTextNode(" "));
            var removeAnchor = global.document.createElement("a");
            removeAnchor.href = "#";
            removeAnchor.textContent = "(remove)";
            (function (mappingId, repId) {
                removeAnchor.onclick = function (event) {
                    if (event && typeof event.preventDefault === "function") {
                        event.preventDefault();
                    }
                    global.removeProvFromHrm(String(mappingId), String(repId));
                    return false;
                };
            })(entry.id, reportId);
            row.appendChild(removeAnchor);
            container.appendChild(row);
        }
    };

    global.addComment = function (reportId) {
        var field = byId("commentField_" + reportId + "_hrm");
        var commentText = field ? field.value : "";
        postModify(
            {
                method: "addComment",
                reportId: reportId,
                comment: commentText
            },
            function (result) {
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("commentstatus" + reportId, msg);
            },
            function (message) {
                setStatusText("commentstatus" + reportId, message);
            }
        );
    };

    global.deleteComment = function (commentId, reportId) {
        postModify(
            {
                method: "deleteComment",
                commentId: commentId
            },
            function (result) {
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("commentstatus" + reportId, msg);
            },
            function (message) {
                setStatusText("commentstatus" + reportId, message);
            }
        );
    };

    global.doSignOff = function (reportId, isSign) {
        var signing = Boolean(isSign);
        var body = "method=signOff&signedOff=" + (signing ? "1" : "0")
                + "&reportId=" + encodeURIComponent(String(reportId));

        postModify(
            body,
            function (result) {
                if (!result || result.success !== true) {
                    var errMsg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                    setStatusText("signoffstatus" + reportId, errMsg);
                    return;
                }
                setStatusText("signoffstatus" + reportId, "");
                var btn = byId("signoff" + reportId);
                if (btn) {
                    btn.value = signing ? "Revoke Sign-Off" : "Sign-Off";
                    btn.onclick = function () {
                        global.doSignOff(reportId, !signing);
                    };
                }
                notifyInboxAfterSignOffChange(reportId, signing, result.clearedCount);
                if (signing) {
                    applyPostSignOffWindowLifecycle(reportId);
                }
            },
            function (message) {
                setStatusText("signoffstatus" + reportId, message);
            }
        );
    };

    global.signOffHrm = function (reportId) {
        return global.doSignOff(reportId, true);
    };

    global.revokeSignOffHrm = function (reportId) {
        return global.doSignOff(reportId, false);
    };

    global.makeIndependent = function (reportId) {
        postModify(
            {
                method: "makeIndependent",
                reportId: reportId
            },
            function (result) {
                if (!result || result.success !== true) {
                    var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                    setStatusText("similarstatus" + reportId, msg);
                    return;
                }
                setStatusText("similarstatus" + reportId, "");
                var notice = byId("similarNotice" + reportId);
                if (notice) {
                    clearElement(notice);
                }
            },
            function (message) {
                setStatusText("similarstatus" + reportId, message);
            }
        );
    };

    global.addDemoToHrm = function (reportId) {
        var demoField = byId("demofind" + reportId + "hrm");
        var demoNo = demoField ? demoField.value : "";
        postModify(
            {
                method: "assignDemographic",
                reportId: reportId,
                demographicNo: demoNo
            },
            function (result) {
                if (!result || result.success !== true) {
                    var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                    setStatusText("demostatus" + reportId, msg);
                    return;
                }

                var autoInput = byId("autocompletedemo" + reportId + "hrm");
                var rawLabel = autoInput && typeof autoInput.value === "string" ? autoInput.value : "";
                var parenIndex = rawLabel.indexOf("(");
                var patientDisplay = (parenIndex >= 0 ? rawLabel.substring(0, parenIndex) : rawLabel).trim();

                var statusEl = byId("demostatus" + reportId);
                if (statusEl && global.document) {
                    clearElement(statusEl);
                    var msgSpan = global.document.createElement("span");
                    msgSpan.className = "hrm-demo-status";
                    msgSpan.textContent = result.message || "Success";
                    statusEl.appendChild(msgSpan);
                    statusEl.appendChild(global.document.createTextNode(" "));
                    if (patientDisplay) {
                        statusEl.appendChild(global.document.createTextNode(patientDisplay + " "));
                    }
                    var removeLink = global.document.createElement("a");
                    removeLink.href = "#";
                    removeLink.textContent = "(remove)";
                    removeLink.onclick = function (event) {
                        if (event && typeof event.preventDefault === "function") {
                            event.preventDefault();
                        }
                        global.removeDemoFromHrm(reportId);
                        return false;
                    };
                    statusEl.appendChild(removeLink);
                }

                if (autoInput) {
                    autoInput.style.display = "none";
                }
                global.toggleButtonBar(true, reportId);

                if (Array.isArray(result.providers)) {
                    global.updateHrmProviderAssignments(reportId, result.providers);
                } else if (result.mrpRouted === true) {
                    var rootCard = byId("hrmdoc_" + reportId);
                    var isInline = rootCard && rootCard.getAttribute("data-inbox-inline") === "true";
                    var isFramed = false;
                    try {
                        isFramed = Boolean(global.frameElement);
                    } catch (ignored) {
                        isFramed = true;
                    }
                    if (!isInline && !isFramed) {
                        global.location.reload();
                    } else if (statusEl && global.document) {
                        var mrpDiv = global.document.createElement("div");
                        mrpDiv.className = "hrm-mrp-notice";
                        mrpDiv.textContent = MRP_ROUTED_NOTICE;
                        statusEl.appendChild(mrpDiv);
                    }
                }
            },
            function (message) {
                setStatusText("demostatus" + reportId, message);
            }
        );
    };

    function showDemoFailurePreservingLink(reportId, message) {
        var statusEl = byId("demostatus" + reportId);
        if (!statusEl || !global.document) {
            return;
        }
        var existing = typeof statusEl.querySelector === "function"
                ? statusEl.querySelector(".hrm-demo-status")
                : null;
        if (!existing) {
            existing = global.document.createElement("span");
            existing.className = "hrm-demo-status";
            statusEl.appendChild(global.document.createTextNode(" "));
            statusEl.appendChild(existing);
        }
        existing.textContent = message;
    }

    global.removeDemoFromHrm = function (reportId) {
        postModify(
            {
                method: "removeDemographic",
                reportId: reportId
            },
            function (result) {
                if (!result || result.success !== true) {
                    var errMsg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                    showDemoFailurePreservingLink(reportId, errMsg);
                    return;
                }
                var statusEl = byId("demostatus" + reportId);
                if (statusEl && global.document) {
                    clearElement(statusEl);
                    var msgSpan = global.document.createElement("span");
                    msgSpan.className = "hrm-demo-status";
                    msgSpan.textContent = result.message || "Success";
                    statusEl.appendChild(msgSpan);
                    statusEl.appendChild(global.document.createTextNode(" Not currently linked"));
                }
                var autoInput = byId("autocompletedemo" + reportId + "hrm");
                if (autoInput) {
                    autoInput.value = "";
                    autoInput.style.display = "";
                }
                var demoField = byId("demofind" + reportId + "hrm");
                if (demoField) {
                    demoField.value = "";
                }
                global.toggleButtonBar(false, reportId);
                if (Array.isArray(result.providers)) {
                    global.updateHrmProviderAssignments(reportId, result.providers);
                }
            },
            function (message) {
                showDemoFailurePreservingLink(reportId, message);
            }
        );
    };

    global.addProvToHrm = function (reportId, providerNo) {
        postModify(
            {
                method: "assignProvider",
                reportId: reportId,
                providerNo: providerNo
            },
            function (result) {
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("provstatus" + reportId, msg);
            },
            function (message) {
                setStatusText("provstatus" + reportId, message);
            }
        );
    };

    global.removeProvFromHrm = function (mappingId, reportId) {
        postModify(
            {
                method: "removeProvider",
                providerMappingId: mappingId
            },
            function (result) {
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("provstatus" + reportId, msg);
            },
            function (message) {
                setStatusText("provstatus" + reportId, message);
            }
        );
    };

    global.makeActiveSubClass = function (reportId, subClassId) {
        postModify(
            {
                method: "makeActiveSubClass",
                reportId: reportId,
                subClassId: subClassId
            },
            function (result) {
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("subclassstatus" + reportId, msg);
                if (result && result.success === true && global.location
                        && typeof global.location.reload === "function") {
                    global.location.reload();
                }
            },
            function (message) {
                setStatusText("subclassstatus" + reportId, message);
            }
        );
    };

    global.printHrm = function (hrmReportId) {
        var encodedId = encodeURIComponent(String(hrmReportId));
        global.location.href = getContextPath() + "/hospitalReportManager/PrintHRMReport?segmentId="
                + encodedId + "&hrmReportId=" + encodedId;
    };

    global.setDescription = function (reportId) {
        var key = String(reportId);
        var attempt = (descriptionAttempts[key] || 0) + 1;
        descriptionAttempts[key] = attempt;

        var field = byId("descriptionField_" + reportId + "_hrm");
        var text = field && typeof field.value === "string" ? field.value : "";
        var maxAttr = field && typeof field.getAttribute === "function"
                ? parseInt(field.getAttribute("data-max-code-points"), 10)
                : 255;
        var maxCodePoints = !isNaN(maxAttr) && maxAttr > 0 ? maxAttr : 255;

        if (Array.from(text).length > maxCodePoints) {
            var tooLong = field && typeof field.getAttribute === "function"
                    ? field.getAttribute("data-too-long-message")
                    : null;
            setStatusText("descriptionstatus" + reportId,
                    tooLong && tooLong.trim() !== "" ? tooLong : DEFAULT_TOO_LONG_MESSAGE);
            return;
        }

        postModify(
            {
                method: "setDescription",
                reportId: reportId,
                description: text
            },
            function (result) {
                if (descriptionAttempts[key] !== attempt) {
                    return;
                }
                var msg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                setStatusText("descriptionstatus" + reportId, msg);
            },
            function (message) {
                if (descriptionAttempts[key] !== attempt) {
                    return;
                }
                setStatusText("descriptionstatus" + reportId, message);
            }
        );
    };

    global.editCategory = function (reportId) {
        var chooseEl = byId("chooseCategory_" + reportId);
        var showEl = byId("showCategory_" + reportId);
        if (chooseEl) {
            chooseEl.style.display = "";
        }
        if (showEl) {
            showEl.style.display = "none";
        }
    };

    global.updateCategory = function (reportId) {
        var selectEl = byId("selectedCategory_" + reportId);
        if (!selectEl) {
            return;
        }
        var categoryId = selectEl.value;
        if (categoryId == null || String(categoryId).trim() === "") {
            return;
        }
        var selectedOption = selectEl.options && selectEl.selectedIndex >= 0
                ? selectEl.options[selectEl.selectedIndex]
                : null;
        var selectedLabel = selectedOption ? selectedOption.text : "";

        postModify(
            {
                method: "updateCategory",
                reportId: reportId,
                categoryId: categoryId
            },
            function (result) {
                if (!result || result.success !== true) {
                    var errMsg = result && result.message ? result.message : DEFAULT_ERROR_MESSAGE;
                    setStatusText("categorystatus" + reportId, errMsg);
                    return;
                }
                setStatusText("categorystatus" + reportId, "");
                var labelEl = byId("hrmCategory_" + reportId);
                if (labelEl) {
                    labelEl.textContent = selectedLabel;
                }
                var chooseEl = byId("chooseCategory_" + reportId);
                var showEl = byId("showCategory_" + reportId);
                if (chooseEl) {
                    chooseEl.style.display = "none";
                }
                if (showEl) {
                    showEl.style.display = "";
                }
            },
            function (message) {
                setStatusText("categorystatus" + reportId, message);
            }
        );
    };

    global.setupHrmDemoAutoCompletion = function (docId) {
        if (!global.jQuery) {
            return;
        }
        var $input = global.jQuery("#autocompletedemo" + docId + "hrm");
        if (!$input.length || typeof $input.autocomplete !== "function") {
            return;
        }
        $input.autocomplete({
            minLength: 2,
            source: function (request, response) {
                var activeBox = byId("activeOnly" + docId + "hrm");
                var activeOnly = !activeBox || Boolean(activeBox.checked);
                global.jQuery.ajax({
                    url: getContextPath() + "/demographic/SearchDemographic",
                    type: "POST",
                    dataType: "json",
                    data: {
                        jqueryJSON: "true",
                        activeOnly: String(activeOnly),
                        term: request.term
                    },
                    success: function (data) {
                        response(Array.isArray(data) ? data : []);
                    },
                    error: function () {
                        response([]);
                    }
                });
            },
            select: function (event, ui) {
                if (ui && ui.item) {
                    var inputEl = byId("autocompletedemo" + docId + "hrm");
                    var demoField = byId("demofind" + docId + "hrm");
                    if (inputEl) {
                        inputEl.value = ui.item.label || "";
                    }
                    if (demoField) {
                        demoField.value = ui.item.value || "";
                    }
                    global.addDemoToHrm(docId);
                }
                return false;
            }
        });
    };
})(window);
