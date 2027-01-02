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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

var selected = [];
var splitSaveController = null;

/**
 * Opens a secondary browser window for newly split documents.
 *
 * @param {number} height Popup viewport height in pixels
 * @param {number} width  Popup viewport width in pixels
 * @param {string} url    Target same-origin URL
 * @param {string} name   Window name
 * @returns {Window|null} Opened window handle
 * @since 2026-12-19
 */
window.popup = function (height, width, url, name) {
    var features = "height=" + height + ",width=" + width
        + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
    var handle = window.open(url, name, features);
    if (handle && typeof handle.focus === "function") {
        handle.focus();
    }
    return handle;
};

(function () {
    "use strict";

    var SVG_NS = "http://www.w3.org/2000/svg";
    var HEX64_PATTERN = /^[0-9a-fA-F]{64}$/;
    var MAX_INT32 = 2147483647;

    function mutationMessages() {
        var m = window.CarlosDocumentMutationMessages || {};
        return {
            pending: m.pending || "Saving document changes.",
            waiting: m.waiting || "Waiting for document capacity. Changes will continue automatically.",
            cancel: m.cancel || "Cancel waiting",
            cancelled: m.cancelled || "Waiting cancelled. No document changes were accepted.",
            rejected: m.rejected || "The document change was not accepted. Check the selection and try again.",
            uncertain: m.uncertain || "The document change could not be confirmed. Check the document before trying again.",
            saved: m.saved || "Document changes saved.",
            sourceChanged: m.sourceChanged || "The document changed. Reload it and check the pages before trying again.",
            sourceUnavailable: m.sourceUnavailable || "The document version could not be verified. Reload it before making changes."
        };
    }

    function isMutationLocked() {
        return Boolean(splitSaveController && typeof splitSaveController.isLocked === "function" && splitSaveController.isLocked());
    }

    function createSvgIcon(pathD) {
        var svg = document.createElementNS(SVG_NS, "svg");
        svg.setAttribute("aria-hidden", "true");
        svg.setAttribute("viewBox", "0 0 16 16");
        svg.setAttribute("width", "14");
        svg.setAttribute("height", "14");
        svg.setAttribute("fill", "currentColor");
        var path = document.createElementNS(SVG_NS, "path");
        path.setAttribute("d", pathD);
        svg.appendChild(path);
        return svg;
    }

    function createControlButton(label, pathD, onClick) {
        var btn = document.createElement("button");
        btn.type = "button";
        btn.className = "carlos-split-page-btn";
        btn.setAttribute("aria-label", label);
        btn.title = label;
        btn.appendChild(createSvgIcon(pathD));
        btn.addEventListener("click", function (event) {
            event.stopPropagation();
            if (isMutationLocked()) {
                return;
            }
            onClick();
        });
        return btn;
    }

    function refreshSelectedGlobal() {
        var nodes = document.querySelectorAll("#carlos-split-workspace div[rotate].selected");
        if (typeof jQuery === "function") {
            selected = jQuery(nodes);
        } else {
            selected = Array.prototype.slice.call(nodes);
        }
        var toggles = document.querySelectorAll("#carlos-split-workspace .carlos-split-page-select");
        for (var i = 0; i < toggles.length; i++) {
            var chosen = toggles[i].parentNode.parentNode.classList.contains("selected");
            toggles[i].setAttribute("aria-pressed", chosen ? "true" : "false");
        }
    }

    function clearSelection() {
        var current = document.querySelectorAll("#carlos-split-workspace div[rotate].selected");
        for (var i = 0; i < current.length; i++) {
            current[i].classList.remove("selected");
        }
        refreshSelectedGlobal();
    }

    function selectWrapper(wrapper, additive) {
        if (!additive) {
            clearSelection();
            wrapper.classList.add("selected");
        } else {
            wrapper.classList.toggle("selected");
        }
        refreshSelectedGlobal();
    }

    function rotatePageWrapper(wrapper) {
        if (!wrapper || isMutationLocked()) {
            return;
        }
        var currentEl = wrapper.querySelector("canvas.page, img.page");
        if (!currentEl) {
            return;
        }
        var origSource = wrapper._carlosOrigPageSource || currentEl;
        wrapper._carlosOrigPageSource = origSource;

        var prevAngle = parseInt(wrapper.getAttribute("rotate"), 10);
        if (isNaN(prevAngle)) {
            prevAngle = 0;
        }
        wrapper.setAttribute("rotate", String((prevAngle + 90) % 360));

        // An image without a src yet also counts as complete, but has no size.
        if (origSource.complete && origSource.naturalWidth) {
            drawRotatedPage(wrapper);
        } else if (!wrapper._carlosRotatesOnLoad) {
            // A canvas drawn now would stay empty: the loader gives up on an image that is no longer in the page.
            wrapper._carlosRotatesOnLoad = true;
            origSource.addEventListener("load", function () {
                if (wrapper.getAttribute("rotate") !== "0") {
                    drawRotatedPage(wrapper);
                }
            }, { once: true });
        }
    }

    /** Replaces the page picture by its loaded image, turned by the wrapper's rotate attribute. */
    function drawRotatedPage(wrapper) {
        var currentEl = wrapper.querySelector("canvas.page, img.page");
        var origSource = wrapper._carlosOrigPageSource;
        var nextAngle = parseInt(wrapper.getAttribute("rotate"), 10);

        var srcW = origSource.naturalWidth || origSource.width || 100;
        var srcH = origSource.naturalHeight || origSource.height || 100;

        var rotated = document.createElement("canvas");
        rotated.className = "page";
        if (nextAngle === 90 || nextAngle === 270) {
            rotated.width = srcH;
            rotated.height = srcW;
        } else {
            rotated.width = srcW;
            rotated.height = srcH;
        }
        rotated.angle = nextAngle;

        var context2d = typeof rotated.getContext === "function" ? rotated.getContext("2d") : null;
        if (context2d) {
            context2d.save();
            context2d.translate(rotated.width / 2, rotated.height / 2);
            context2d.rotate((nextAngle * Math.PI) / 180);
            context2d.drawImage(origSource, -srcW / 2, -srcH / 2, srcW, srcH);
            context2d.restore();
        }

        if (window.CarlosDocumentImages && typeof window.CarlosDocumentImages.retain === "function") {
            window.CarlosDocumentImages.retain(currentEl, rotated);
        }

        if (currentEl.parentNode === wrapper) {
            wrapper.replaceChild(rotated, currentEl);
        }
    }

    function openZoomDialog(wrapper) {
        if (typeof jQuery !== "function" || !wrapper) {
            return;
        }
        var visual = wrapper.querySelector("canvas.page, img.page");
        if (!visual) {
            return;
        }
        var container = document.createElement("div");
        container.className = "carlos-split-zoom-container";

        var previewNode;
        if (visual.tagName && visual.tagName.toUpperCase() === "CANVAS") {
            previewNode = document.createElement("canvas");
            previewNode.width = visual.width;
            previewNode.height = visual.height;
            previewNode.className = "carlos-split-zoom-media";
            var zoomCtx = typeof previewNode.getContext === "function" ? previewNode.getContext("2d") : null;
            if (zoomCtx) {
                zoomCtx.drawImage(visual, 0, 0);
            }
        } else {
            previewNode = document.createElement("img");
            previewNode.className = "carlos-split-zoom-media";
            previewNode.alt = visual.alt || "Page preview";
            if (visual.src) {
                previewNode.src = visual.src;
            }
        }

        if (window.CarlosDocumentImages && typeof window.CarlosDocumentImages.retain === "function") {
            window.CarlosDocumentImages.retain(visual, previewNode);
        }

        container.appendChild(previewNode);
        var numEl = wrapper.querySelector("span.num");
        var pageLabel = numEl ? "Page " + numEl.textContent : "Page Preview";

        var $dialog = jQuery(container);
        if (typeof $dialog.dialog === "function") {
            $dialog.dialog({
                modal: true,
                title: pageLabel,
                width: Math.min(820, (window.innerWidth || 900) - 60),
                close: function () {
                    $dialog.dialog("destroy");
                    if (container.parentNode) {
                        container.parentNode.removeChild(container);
                    }
                }
            });
        }
    }

    function moveListItemInBuilder(li, direction) {
        if (!li || !li.parentNode || li.parentNode.id !== "builder") {
            return;
        }
        var parent = li.parentNode;
        if (direction < 0 && li.previousElementSibling) {
            // The neighbour moves, so the keyboard focus stays in the page being moved.
            parent.insertBefore(li.previousElementSibling, li.nextElementSibling);
        } else if (direction > 0 && li.nextElementSibling) {
            parent.insertBefore(li.nextElementSibling, li);
        }
    }

    function readCsrfInput(workspace) {
        if (!workspace) {
            return { name: "CSRF-TOKEN", value: "" };
        }
        var inputs = workspace.querySelectorAll('input[type="hidden"]');
        for (var i = 0; i < inputs.length; i++) {
            var input = inputs[i];
            if (input.id !== "splitSourceRevision" && input.name) {
                return { name: input.name, value: input.value || "" };
            }
        }
        return { name: "CSRF-TOKEN", value: "" };
    }

    function readSourceRevision() {
        var el = document.getElementById("splitSourceRevision");
        return el && typeof el.value === "string" ? el.value.trim() : "";
    }

    function setToolbarDisabled(locked) {
        var items = document.querySelectorAll("#carlos-split-toolbar-list button:not(#carlos-split-close)");
        for (var i = 0; i < items.length; i++) {
            if (locked) {
                items[i].setAttribute("aria-disabled", "true");
            } else {
                items[i].removeAttribute("aria-disabled");
            }
        }
    }

    function updateStatus(statusEl, message, isAlert) {
        if (!statusEl) {
            return;
        }
        statusEl.setAttribute("role", isAlert ? "alert" : "status");
        statusEl.textContent = message || "";
    }

    function initSplitWorkspace() {
        var workspace = document.getElementById("carlos-split-workspace");
        var picker = document.getElementById("picker");
        var builder = document.getElementById("builder");
        var toolbar = document.getElementById("carlos-split-toolbar");
        if (!workspace || !picker || !builder || !toolbar) {
            return;
        }

        var msgs = mutationMessages();
        var documentId = (workspace.dataset && workspace.dataset.documentId) ? workspace.dataset.documentId : "";
        var queueId = (workspace.dataset && workspace.dataset.queueId && workspace.dataset.queueId.trim())
            ? workspace.dataset.queueId.trim()
            : "1";
        var patientName = (workspace.dataset && workspace.dataset.patientName) ? workspace.dataset.patientName : "";

        var selectPageLabel = (workspace.dataset && workspace.dataset.selectPageLabel) || "Select page {0}";
        var unsavedPagesLabel = (workspace.dataset && workspace.dataset.unsavedPagesLabel)
            || "The pages you arranged have not been saved. Close this window anyway?";

        // Append mutation status and cancel-waiting button inside #carlos-split-toolbar
        var statusEl = document.getElementById("split-save-status");
        if (!statusEl) {
            statusEl = document.createElement("span");
            statusEl.id = "split-save-status";
            statusEl.setAttribute("role", "status");
            statusEl.setAttribute("aria-live", "polite");
            toolbar.appendChild(statusEl);
        }

        var cancelBtn = document.getElementById("split-save-cancel");
        if (!cancelBtn) {
            cancelBtn = document.createElement("button");
            cancelBtn.type = "button";
            cancelBtn.id = "split-save-cancel";
            cancelBtn.hidden = true;
            cancelBtn.textContent = msgs.cancel;
            toolbar.appendChild(cancelBtn);
        }

        // Wrap each #picker img.page in <div rotate="0"> with page badge and controls
        var pickerImages = picker.querySelectorAll("img.page");
        for (var i = 0; i < pickerImages.length; i++) {
            var img = pickerImages[i];
            var li = img.parentNode;
            if (!li) {
                continue;
            }
            var wrapper = document.createElement("div");
            wrapper.setAttribute("rotate", "0");
            wrapper._carlosOrigPageSource = img;

            var numSpan = document.createElement("span");
            numSpan.className = "num";
            numSpan.textContent = String(i + 1);

            var controls = document.createElement("div");
            controls.className = "carlos-split-page-controls";

            (function (targetWrapper, targetLi, pageNumber) {
                // The page picture answers only to the mouse; this button selects the page from the keyboard.
                var selectBtn = createControlButton(
                    selectPageLabel.replace("{0}", String(pageNumber)),
                    "M6.5 11.56 3.22 8.28a.75.75 0 0 1 1.06-1.06L6.5 9.44l5.22-5.22a.75.75 0 1 1 1.06 1.06L6.5 11.56z",
                    function () { selectWrapper(targetWrapper, true); }
                );
                selectBtn.classList.add("carlos-split-page-select");
                selectBtn.setAttribute("aria-pressed", "false");
                controls.appendChild(selectBtn);
                controls.appendChild(createControlButton(
                    "Move page earlier",
                    "M10.28 3.22a.75.75 0 0 1 0 1.06L6.56 8l3.72 3.72a.75.75 0 1 1-1.06 1.06l-4.25-4.25a.75.75 0 0 1 0-1.06l4.25-4.25a.75.75 0 0 1 1.06 0z",
                    function () { moveListItemInBuilder(targetLi, -1); }
                ));
                controls.appendChild(createControlButton(
                    "Move page later",
                    "M5.72 3.22a.75.75 0 0 1 1.06 0l4.25 4.25a.75.75 0 0 1 0 1.06l-4.25 4.25a.75.75 0 1 1-1.06-1.06L9.44 8 5.72 4.28a.75.75 0 0 1 0-1.06z",
                    function () { moveListItemInBuilder(targetLi, 1); }
                ));
                controls.appendChild(createControlButton(
                    "Rotate page clockwise",
                    "M8 2.5a5.5 5.5 0 1 0 5.3 7 .75.75 0 1 1 1.44.4A7 7 0 1 1 8 1v1.5zm1.5-2 3.5 2.5-3.5 2.5V.5z",
                    function () { rotatePageWrapper(targetWrapper); }
                ));

                targetWrapper.addEventListener("click", function (event) {
                    if (isMutationLocked()) {
                        return;
                    }
                    selectWrapper(targetWrapper, Boolean(event.shiftKey));
                });
                targetWrapper.addEventListener("dblclick", function () {
                    openZoomDialog(targetWrapper);
                });
            })(wrapper, li, i + 1);

            li.replaceChild(wrapper, img);
            wrapper.appendChild(img);
            wrapper.appendChild(numSpan);
            wrapper.appendChild(controls);
        }

        var pinnedCsrf = { name: "CSRF-TOKEN", value: "" };
        var pinnedRevision = "";

        if (window.CarlosDocumentMutation && typeof window.CarlosDocumentMutation.create === "function") {
            splitSaveController = window.CarlosDocumentMutation.create({
                beforeSend: function () {
                    var liveCsrf = readCsrfInput(workspace);
                    var liveRevision = readSourceRevision();
                    return HEX64_PATTERN.test(pinnedRevision)
                        && liveRevision === pinnedRevision
                        && Boolean(pinnedCsrf.value)
                        && liveCsrf.value === pinnedCsrf.value;
                },
                send: function (body) {
                    var base = typeof ctx === "string" ? ctx : (workspace.dataset.contextPath || "");
                    var headers = {
                        "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8"
                    };
                    headers[pinnedCsrf.name || "CSRF-TOKEN"] = pinnedCsrf.value;
                    if (pinnedCsrf.name !== "CSRF-TOKEN") {
                        headers["CSRF-TOKEN"] = pinnedCsrf.value;
                    }
                    return fetch(base + "/documentManager/SplitDocumentPages", {
                        method: "POST",
                        credentials: "same-origin",
                        redirect: "error",
                        headers: headers,
                        body: body
                    }).then(function (resp) {
                        var retryAfter = resp.headers && typeof resp.headers.get === "function"
                            ? resp.headers.get("Retry-After")
                            : null;
                        return resp.text().then(function (text) {
                            var parsed = null;
                            try {
                                parsed = text ? JSON.parse(text) : null;
                            } catch (_err) {
                                parsed = null;
                            }
                            return { status: resp.status, retryAfter: retryAfter, data: parsed };
                        });
                    });
                },
                isSuccess: function (data) {
                    return Boolean(data)
                        && Number.isSafeInteger(data.newDocNum)
                        && data.newDocNum >= 1
                        && data.newDocNum <= MAX_INT32;
                },
                onState: function (state) {
                    var locked = state !== "idle";
                    setToolbarDisabled(locked);
                    builder.setAttribute("aria-busy", (state === "pending" || state === "waiting") ? "true" : "false");
                    cancelBtn.hidden = state !== "waiting";
                    if (state === "pending") {
                        updateStatus(statusEl, msgs.pending, false);
                    } else if (state === "waiting") {
                        updateStatus(statusEl, msgs.waiting, false);
                    }
                },
                onSuccess: function (data) {
                    updateStatus(statusEl, msgs.saved, false);
                    while (builder.firstChild) {
                        builder.removeChild(builder.firstChild);
                    }
                    clearSelection();
                    var base = typeof ctx === "string" ? ctx : (workspace.dataset.contextPath || "");
                    var targetUrl = base + "/documentManager/ViewShowDocument?segmentID="
                        + encodeURIComponent(String(data.newDocNum))
                        + "&demoName=" + encodeURIComponent(patientName)
                        + "&inWindow=true";
                    window.popup(700, 960, targetUrl, "ViewShowDocument_" + data.newDocNum);
                },
                onRejected: function (data) {
                    var msg = (data && data.sourceChanged)
                        ? msgs.sourceChanged
                        : ((data && typeof data.error === "string" && data.error) ? data.error : msgs.rejected);
                    updateStatus(statusEl, msg, true);
                },
                onUncertain: function () {
                    updateStatus(statusEl, msgs.uncertain, true);
                },
                onCancelled: function () {
                    updateStatus(statusEl, msgs.cancelled, false);
                }
            });
        }

        cancelBtn.addEventListener("click", function () {
            if (splitSaveController && typeof splitSaveController.cancelWaiting === "function") {
                splitSaveController.cancelWaiting();
            }
        });

        var addBtn = document.getElementById("tool_add");
        if (addBtn) {
            addBtn.addEventListener("click", function () {
                if (isMutationLocked()) {
                    return;
                }
                var chosen = picker.querySelectorAll("div[rotate].selected");
                for (var idx = 0; idx < chosen.length; idx++) {
                    var itemLi = chosen[idx].parentNode;
                    if (itemLi && itemLi.parentNode === picker) {
                        builder.appendChild(itemLi);
                    }
                }
                clearSelection();
            });
        }

        var removeBtn = document.getElementById("tool_remove");
        if (removeBtn) {
            removeBtn.addEventListener("click", function () {
                if (isMutationLocked()) {
                    return;
                }
                var chosen = builder.querySelectorAll("div[rotate].selected");
                for (var idx = 0; idx < chosen.length; idx++) {
                    var itemLi = chosen[idx].parentNode;
                    if (itemLi && itemLi.parentNode === builder) {
                        picker.appendChild(itemLi);
                    }
                }
                clearSelection();
            });
        }

        var rotateBtn = document.getElementById("tool_rotate");
        if (rotateBtn) {
            rotateBtn.addEventListener("click", function () {
                if (isMutationLocked()) {
                    return;
                }
                var chosen = document.querySelectorAll("#carlos-split-workspace div[rotate].selected");
                for (var idx = 0; idx < chosen.length; idx++) {
                    rotatePageWrapper(chosen[idx]);
                }
            });
        }

        var saveBtn = document.getElementById("tool_savecontinue");
        if (saveBtn) {
            saveBtn.addEventListener("click", function () {
                if (isMutationLocked() || !splitSaveController) {
                    return;
                }
                var builderWrappers = builder.querySelectorAll("div[rotate]");
                if (builderWrappers.length === 0) {
                    return;
                }

                var rev = readSourceRevision();
                var csrf = readCsrfInput(workspace);
                if (!HEX64_PATTERN.test(rev)) {
                    updateStatus(statusEl, msgs.sourceUnavailable, true);
                    return;
                }
                if (!csrf.value) {
                    updateStatus(statusEl, msgs.rejected, true);
                    return;
                }

                pinnedCsrf = csrf;
                pinnedRevision = rev;

                var params = [
                    "document=" + encodeURIComponent(documentId),
                    "queueID=" + encodeURIComponent(queueId),
                    "CSRF-TOKEN=" + encodeURIComponent(csrf.value),
                    "sourceRevision=" + encodeURIComponent(rev)
                ];

                for (var idx = 0; idx < builderWrappers.length; idx++) {
                    var wrap = builderWrappers[idx];
                    var badge = wrap.querySelector("span.num");
                    var pageNum = badge ? badge.textContent.trim() : "";
                    var rotVal = wrap.getAttribute("rotate") || "0";
                    if (pageNum) {
                        params.push("page=" + encodeURIComponent(pageNum + "," + rotVal));
                    }
                }

                splitSaveController.start(params.join("&"));
            });
        }

        var closeConfirmed = false;

        /** The question to ask before the window closes, or an empty text when nothing would be lost. */
        function closeQuestion() {
            if (isMutationLocked()) {
                return "A document split is still in progress. Close this window anyway?";
            }
            return builder.querySelector("div[rotate]") ? unsavedPagesLabel : "";
        }

        var closeBtn = document.getElementById("carlos-split-close");
        if (closeBtn) {
            closeBtn.addEventListener("click", function () {
                var question = closeQuestion();
                if (question && typeof window.confirm === "function") {
                    if (!window.confirm(question)) {
                        return;
                    }
                    closeConfirmed = true;
                    // The browser keeps a window open that no script has opened; its pages must stay protected.
                    setTimeout(function () { closeConfirmed = false; }, 2000);
                }
                if (typeof window.close === "function") {
                    window.close();
                }
            });
        }

        window.addEventListener("pagehide", function () {
            if (splitSaveController && typeof splitSaveController.hide === "function") {
                splitSaveController.hide();
            }
        });
        window.addEventListener("pageshow", function () {
            if (splitSaveController && typeof splitSaveController.show === "function") {
                splitSaveController.show();
            }
        });
        window.addEventListener("beforeunload", function (event) {
            // The browser asks with its own words, so it is not asked again after the question above.
            if (!closeConfirmed && closeQuestion()) {
                event.preventDefault();
                event.returnValue = "";
            }
        });
    }

    if (typeof jQuery === "function") {
        jQuery(initSplitWorkspace);
    } else if (typeof document !== "undefined" && document.addEventListener) {
        document.addEventListener("DOMContentLoaded", initSplitWorkspace);
    }
})();
