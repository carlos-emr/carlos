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
--%><%@ page contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8" %><%@ taglib uri="jakarta.tags.core" prefix="c" %><%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %><%@ taglib uri="carlos" prefix="carlos" %><c:if test="${not empty requestScope.bundleLocale}"><fmt:setLocale value="${requestScope.bundleLocale}"/></c:if><fmt:setBundle basename="oscarResources"/><fmt:message key="tabletSignature.msgSavedSignatureNotShown" var="signatureNotShownNote"/><fmt:message key="tabletSignature.msgNewSignatureNotAdded" var="signatureNotAddedNote"/><c:if test="${requestScope.eformSignatureEnabled}">
(function (global) {
    "use strict";

    var RAW_CONTEXT_PATH = "${carlos:forJavaScript(pageContext.request.contextPath)}";
    var MSG_SAVED_NOT_SHOWN = "${carlos:forJavaScript(signatureNotShownNote)}";
    var MSG_NEW_NOT_ADDED = "${carlos:forJavaScript(signatureNotAddedNote)}";

    var IMAGE_RENDERING_PATH = "/imageRenderingServlet";
    var TABLET_SIGNATURE_PATH = "/signature_pad/tabletSignature";
    var LEGACY_TABLET_SIGNATURE_PATH = "/signature_pad/tabletSignature.jsp";
    var MAX_DIMENSION_PX = 4096;
    var MAX_DIMENSION_PERCENT = 999;

    function normalizeContextPath(raw) {
        if (!raw || typeof raw !== "string") {
            return "";
        }
        var trimmed = raw.trim().replace(/\/+$/, "");
        if (!trimmed || trimmed === "/") {
            return "";
        }
        return trimmed.charAt(0) === "/" ? trimmed : "/" + trimmed;
    }

    var CONTEXT_PATH = normalizeContextPath(RAW_CONTEXT_PATH);

    function currentOrigin() {
        return global.location && global.location.origin ? global.location.origin : "";
    }

    function currentHref() {
        return global.location && global.location.href ? global.location.href : currentOrigin() + "/";
    }

    function expectedPathname(basePath) {
        try {
            return new URL(CONTEXT_PATH + basePath, currentOrigin() + "/").pathname;
        } catch (_e) {
            return CONTEXT_PATH + basePath;
        }
    }

    /**
     * Whether a pathname is the image servlet of another application on this server. A form signed in
     * OSCAR 19, or before the clinic changed its application path, keeps the path it was signed under.
     */
    function isOtherApplicationImagePath(pathname) {
        return pathname.endsWith(IMAGE_RENDERING_PATH)
            && /^\/[^\/]+$/.test(pathname.slice(0, -IMAGE_RENDERING_PATH.length));
    }

    function validateSameOriginPath(rawUrl, expectedPath, allowLegacyJspSuffix, allowOtherApplication) {
        if (typeof rawUrl !== "string") {
            return null;
        }
        var trimmed = rawUrl.trim();
        if (!trimmed) {
            return null;
        }
        var parsed;
        try {
            parsed = new URL(trimmed, currentHref());
        } catch (_e) {
            return null;
        }
        if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
            return null;
        }
        if (parsed.origin !== currentOrigin()) {
            return null;
        }
        if (parsed.username || parsed.password || parsed.hash) {
            return null;
        }

        var canonicalPath = expectedPathname(expectedPath);
        var pathMatches = parsed.pathname === canonicalPath || parsed.pathname === expectedPath;

        if (!pathMatches && allowLegacyJspSuffix && expectedPath === TABLET_SIGNATURE_PATH) {
            var legacyWithContext = expectedPathname(LEGACY_TABLET_SIGNATURE_PATH);
            if (parsed.pathname === legacyWithContext || parsed.pathname === LEGACY_TABLET_SIGNATURE_PATH) {
                pathMatches = true;
            }
        }
        if (!pathMatches && allowOtherApplication && isOtherApplicationImagePath(parsed.pathname)) {
            pathMatches = true;
        }
        if (!pathMatches) {
            return null;
        }
        parsed.pathname = canonicalPath;
        return parsed;
    }

    function unescapeExactLegacyStoredSignatureQuery(raw) {
        var trimmed = raw.trim();
        if (trimmed.indexOf("&amp;") === -1) {
            return trimmed;
        }
        var qIdx = trimmed.indexOf("?");
        if (qIdx === -1) {
            return null;
        }
        var prefix = trimmed.slice(0, qIdx);
        var query = trimmed.slice(qIdx);
        if (prefix.indexOf("&amp;") !== -1) {
            return null;
        }
        var match = /^\?source=signature_stored&amp;digitalSignatureId=([1-9][0-9]*)(?:&amp;r=([0-9]+))?$/.exec(query);
        if (!match) {
            match = /^\?source=signature_stored&digitalSignatureId=([1-9][0-9]*)&amp;r=([0-9]+)$/.exec(query);
        }
        if (!match) {
            return null;
        }
        return prefix + "?source=signature_stored&digitalSignatureId=" + match[1]
            + (match[2] ? "&r=" + match[2] : "");
    }

    /**
     * This server's own address for a stored signature, or null when the text is not one.
     *
     * @param {string} raw the address as saved, or as the signature pad reports it
     * @param {boolean} [isSavedValue] accept a saved form's address under another application path too;
     *     only its signature id is used, and the server checks that id for the signed-in user
     */
    function storedSignatureUrl(raw, isSavedValue) {
        if (typeof raw !== "string") {
            return null;
        }
        var normalizedRaw = unescapeExactLegacyStoredSignatureQuery(raw);
        if (normalizedRaw === null) {
            return null;
        }
        var parsed = validateSameOriginPath(normalizedRaw, IMAGE_RENDERING_PATH, false, isSavedValue === true);
        if (!parsed) {
            return null;
        }
        var sources = parsed.searchParams.getAll("source");
        if (sources.length !== 1 || sources[0] !== "signature_stored") {
            return null;
        }
        var ids = parsed.searchParams.getAll("digitalSignatureId");
        if (ids.length !== 1 || !/^[1-9][0-9]*$/.test(ids[0])) {
            return null;
        }
        return parsed.pathname + "?source=signature_stored&digitalSignatureId=" + ids[0] + "&r=" + Date.now();
    }

    // EFormPdfSignatureSplicer reads the same options for the PDF, and asks for approval where only a
    // browser can tell the place. Change both together, and
    // scripts/fixtures/eform/signature-position-cases.json, which drives the tests of both.
    var NUMBER = "(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)";
    var SIZE = new RegExp("^(" + NUMBER + ")(%?)$");
    var OFFSET = new RegExp("^(-?)(" + NUMBER + ")(px|%|em|rem|cm|mm|in|pt)?$");

    function validateDimension(value) {
        if (value === null || value === undefined || value === "") {
            return null;
        }
        var match = SIZE.exec(String(value).trim());
        if (!match) {
            return null;
        }
        var size = Number(match[1]);
        if (match[2]) {
            return size > 0 && size <= MAX_DIMENSION_PERCENT ? size + "%" : null;
        }
        return size >= 1 && size <= MAX_DIMENSION_PX ? String(size) : null;
    }

    function normalizeCssOffset(value) {
        if (value === null || value === undefined || value === "") {
            return null;
        }
        var text = String(value).trim();
        var match = OFFSET.exec(text);
        if (match) {
            return match[1] + Number(match[2]) + (match[3] || "px");
        }
        // Any other offset that the browser knows, such as 5vw or calc(50% - 10px).
        return text === "auto" || (global.CSS && global.CSS.supports("left", text)) ? text : null;
    }

    function notifyUser(message) {
        if (typeof global.alert === "function") {
            global.alert(message);
        }
    }

    function readQueryParam(name) {
        try {
            return new URL(currentHref()).searchParams.get(name);
        } catch (_e) {
            return null;
        }
    }

    function resolveEformDemographicNo(opts, $) {
        if (opts && opts.demographicNo !== undefined && opts.demographicNo !== null && String(opts.demographicNo).trim() !== "") {
            return String(opts.demographicNo).trim();
        }
        var formInput = $("[name='efmdemographic_no']");
        if (formInput.length > 0 && formInput.val()) {
            return String(formInput.val()).trim();
        }
        var fromQuery = readQueryParam("demographic_no");
        return fromQuery ? fromQuery.trim() : "";
    }

    function renderSignatureElement(displayEl, validatedUrl, widthAttr, heightAttr) {
        if (!displayEl) {
            return;
        }
        var img = global.document.createElement("img");
        // Only the server knows whether the signature was imported and belongs to this patient, so a
        // refusal arrives here. An image that a newer signature has replaced says nothing.
        img.onerror = function () {
            if (Array.prototype.indexOf.call(displayEl.children, img) !== -1) {
                renderPlainNotice(displayEl, MSG_SAVED_NOT_SHOWN, false);
            }
        };
        img.src = validatedUrl;
        img.alt = "signature";
        if (widthAttr !== null) {
            img.setAttribute("width", widthAttr);
        }
        if (heightAttr !== null) {
            img.setAttribute("height", heightAttr);
        }
        displayEl.replaceChildren(img);
    }

    function findExistingNotice(displayEl) {
        if (!displayEl || !displayEl.children || typeof displayEl.children.length !== "number") {
            return null;
        }
        for (var i = 0; i < displayEl.children.length; i++) {
            var child = displayEl.children[i];
            if (!child) {
                continue;
            }
            if (child.className === "carlos-signature-notice"
                    || child.tag === "span"
                    || (typeof child.tagName === "string" && child.tagName.toUpperCase() === "SPAN")) {
                return child;
            }
        }
        return null;
    }

    function renderPlainNotice(displayEl, message, preserveExisting) {
        if (!displayEl) {
            return;
        }
        var notice = global.document.createElement("span");
        notice.className = "carlos-signature-notice";
        notice.textContent = message;
        if (preserveExisting) {
            var existing = findExistingNotice(displayEl);
            if (existing) {
                existing.textContent = message;
            } else {
                displayEl.appendChild(notice);
            }
        } else {
            displayEl.replaceChildren(notice);
        }
    }

    function mountSignatureIframe(inputEl, padUrl) {
        var iframe = global.document.createElement("iframe");
        iframe.id = "signatureFrame";
        iframe.setAttribute("width", "500");
        iframe.setAttribute("height", "132");
        iframe.setAttribute("title", "Signature Pad");
        iframe.src = padUrl.pathname + padUrl.search;
        inputEl.replaceChildren(iframe);
    }

    function applyDisplayPosition(displayEl, opts, $) {
        if (!displayEl || !opts) {
            return;
        }
        var left = normalizeCssOffset(opts.left);
        var right = normalizeCssOffset(opts.right);
        var top = normalizeCssOffset(opts.top);
        var bottom = normalizeCssOffset(opts.bottom);
        if (left !== null || right !== null || top !== null || bottom !== null) {
            if (displayEl.style) {
                displayEl.style.position = "absolute";
                if (left !== null) { displayEl.style.left = left; }
                if (right !== null) { displayEl.style.right = right; }
                if (top !== null) { displayEl.style.top = top; }
                if (bottom !== null) { displayEl.style.bottom = bottom; }
            } else if (typeof $ === "function") {
                var cssMap = { position: "absolute" };
                if (left !== null) { cssMap.left = left; }
                if (right !== null) { cssMap.right = right; }
                if (top !== null) { cssMap.top = top; }
                if (bottom !== null) { cssMap.bottom = bottom; }
                var jqDisplay = $("#signatureDisplay");
                if (jqDisplay && typeof jqDisplay.css === "function") {
                    jqDisplay.css(cssMap);
                }
            }
        }
    }

    function finalizePadUrl(rawPadUrl, demographicNo, allowLegacyJspSuffix) {
        var padUrl = validateSameOriginPath(rawPadUrl, TABLET_SIGNATURE_PATH, allowLegacyJspSuffix);
        if (!padUrl) {
            return null;
        }
        var demoStr = demographicNo === null || demographicNo === undefined ? "" : String(demographicNo).trim();
        if (/^[1-9][0-9]*$/.test(demoStr)) {
            padUrl.searchParams.set("demographicNo", demoStr);
        } else {
            var reqId = padUrl.searchParams.get("signatureRequestId");
            if (!reqId || !reqId.trim()) {
                return null;
            }
        }
        return padUrl;
    }

    var signatureControl = {
        // Installed forms read both flags as plain values, here and on the object that initialize returns:
        // whether the pad holds a signature that is not saved, and whether its last signature was saved.
        isSignatureDirty: false,
        isSignatureSaved: false,
        initialize: function (options) {
            if (typeof global.jQuery === "undefined") {
                notifyUser("Signature control requires jQuery.");
                return;
            }
            var $ = global.jQuery;
            var opts = options || {};
            var isEformMode = options === null || options === undefined || Boolean(opts.eform);
            var controller = {};
            var setFlags = function (isDirty, isSaved) {
                [signatureControl, controller].forEach(function (target) {
                    target.isSignatureDirty = isDirty;
                    target.isSignatureSaved = isSaved;
                });
            };
            setFlags(false, false);

            // A form's own handler gets every pad event and shows and keeps the signature itself.
            var callOwnHandler = function (noticeEl, saveToDbDisabled) {
                return function (eventData) {
                    if (eventData) {
                        setFlags(Boolean(eventData.isDirty), false);
                        if (eventData.isSave && !saveToDbDisabled) {
                            var validated = storedSignatureUrl(eventData.storedImageUrl);
                            if (!validated) {
                                renderPlainNotice(noticeEl, MSG_NEW_NOT_ADDED, true);
                                return;
                            }
                            eventData = Object.assign({}, eventData, { storedImageUrl: validated });
                        }
                        setFlags(Boolean(eventData.isDirty), Boolean(eventData.isSave));
                    }
                    opts.signatureHandler(eventData);
                };
            };

            if (isEformMode) {
                var canonicalPadHref = CONTEXT_PATH + TABLET_SIGNATURE_PATH + "?inWindow=true&saveToDB=true";
                var demographicNo = resolveEformDemographicNo(opts, $);

                var inputEl = global.document.querySelector("#signatureInput");
                if (!inputEl) {
                    var doNotPrint = global.document.querySelector(".DoNotPrint");
                    if (!doNotPrint) {
                        notifyUser("Signature input container not found.");
                        return controller;
                    }
                    inputEl = global.document.createElement("div");
                    inputEl.id = "signatureInput";
                    doNotPrint.appendChild(inputEl);
                }

                var displayEl = global.document.querySelector("#signatureDisplay");
                var valueEl = global.document.querySelector("#signatureValue");
                var widthAttr = validateDimension(opts.width);
                var heightAttr = validateDimension(opts.height);

                applyDisplayPosition(displayEl, opts, $);

                var showAndStore = function (validatedUrl) {
                    renderSignatureElement(displayEl, validatedUrl, widthAttr, heightAttr);
                    if (valueEl) {
                        valueEl.value = validatedUrl;
                    }
                };

                if (valueEl && valueEl.value && valueEl.value.trim() !== "") {
                    var initialValidated = storedSignatureUrl(valueEl.value, true);
                    if (initialValidated) {
                        showAndStore(initialValidated);
                    } else {
                        renderPlainNotice(displayEl, MSG_SAVED_NOT_SHOWN, false);
                    }
                }

                var showNewSignature = function (eventData) {
                    if (!eventData) {
                        return;
                    }
                    setFlags(Boolean(eventData.isDirty), false);
                    if (!eventData.isSave) {
                        return;
                    }
                    var validated = storedSignatureUrl(eventData.storedImageUrl);
                    if (validated) {
                        setFlags(Boolean(eventData.isDirty), true);
                        showAndStore(validated);
                    } else {
                        renderPlainNotice(displayEl, MSG_NEW_NOT_ADDED, true);
                    }
                };

                global.signatureHandler = typeof opts.signatureHandler === "function"
                    ? callOwnHandler(displayEl, false)
                    : showNewSignature;

                var eformPadUrl = finalizePadUrl(canonicalPadHref, demographicNo, false);
                if (!eformPadUrl) {
                    return controller;
                }
                mountSignatureIframe(inputEl, eformPadUrl);
                return controller;
            }

            // Non-eForm mode
            if (!opts.sigHTML || opts.demographicNo === null || opts.demographicNo === undefined
                    || String(opts.demographicNo).trim() === "") {
                notifyUser("Signature control requires sigHTML and demographicNo.");
                return controller;
            }

            var nonEformPadUrl = finalizePadUrl(opts.sigHTML, opts.demographicNo, true);
            if (!nonEformPadUrl) {
                return controller;
            }

            var targetInputSelector = opts.signatureInput || "#signatureInput";
            var targetInputEl = $(targetInputSelector).get(0);
            if (!targetInputEl) {
                return controller;
            }

            var targetDisplayEl = opts.signatureDisplay
                ? $(opts.signatureDisplay).get(0)
                : global.document.querySelector("#signatureDisplay");
            var targetValueEl = opts.signatureValue
                ? $(opts.signatureValue).get(0)
                : global.document.querySelector("#signatureValue");
            var nonEformWidth = validateDimension(opts.width);
            var nonEformHeight = validateDimension(opts.height);
            var saveToDbDisabled = nonEformPadUrl.searchParams.get("saveToDB") === "false";

            var defaultRefresh = function (validatedEvent) {
                renderSignatureElement(targetDisplayEl, validatedEvent.storedImageUrl, nonEformWidth, nonEformHeight);
                if (targetValueEl) {
                    targetValueEl.value = validatedEvent.storedImageUrl;
                }
            };

            var refreshCallback = typeof opts.refreshImage === "function" ? opts.refreshImage : defaultRefresh;

            var handleSignatureEvent = function (eventData) {
                if (!eventData) {
                    return;
                }
                setFlags(Boolean(eventData.isDirty), false);
                if (eventData.isSave) {
                    var validated = storedSignatureUrl(eventData.storedImageUrl);
                    if (!validated) {
                        renderPlainNotice(targetDisplayEl, MSG_NEW_NOT_ADDED, true);
                        return;
                    }
                    setFlags(Boolean(eventData.isDirty), true);
                    var canonicalEvent = Object.assign({}, eventData, { storedImageUrl: validated });
                    refreshCallback(canonicalEvent);
                }
            };

            global.signatureHandler = typeof opts.signatureHandler === "function"
                ? callOwnHandler(targetDisplayEl, saveToDbDisabled)
                : handleSignatureEvent;

            mountSignatureIframe(targetInputEl, nonEformPadUrl);
            return controller;
        }
    };

    global.storedSignatureUrl = storedSignatureUrl;
    global.signatureControl = signatureControl;
})(window);
</c:if>
