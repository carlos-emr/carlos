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
<%@ page contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:if test="${not empty bundleLocale}">
    <fmt:setLocale value="${bundleLocale}"/>
</c:if>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="tabletSignature.msgSavedSignatureNotShown" var="savedSignatureNotShownText"/>
<fmt:message key="tabletSignature.msgNewSignatureNotAdded" var="newSignatureNotAddedText"/>
<c:if test="${eformSignatureEnabled}">
var storedSignatureUrl;
var signatureControl;
(function () {
    "use strict";

    if (typeof jQuery == "undefined") {
        alert("The signatureControl library requires jQuery.");
    }

    var contextBase = "${carlos:forJavaScript(pageContext.request.contextPath)}".replace(/\/+$/, "");
    var msgSavedNotShown = "${carlos:forJavaScript(savedSignatureNotShownText)}";
    var msgNewNotAdded = "${carlos:forJavaScript(newSignatureNotAddedText)}";

    var STORED_IMG_PATH = "/imageRenderingServlet";
    var PAD_PATH = "/signature_pad/tabletSignature";
    var MAX_DIMENSION_PX = 4096;

    function normalizeSameOriginUrl(raw, expectedPath, allowLegacyJsp) {
        if (typeof raw !== "string") {
            return null;
        }
        var trimmed = raw.trim();
        if (!trimmed) {
            return null;
        }
        var parsed;
        try {
            parsed = new URL(trimmed, window.location.href);
        } catch (err) {
            return null;
        }
        if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
            return null;
        }
        if (parsed.origin !== window.location.origin) {
            return null;
        }
        if (parsed.username || parsed.password || parsed.hash) {
            return null;
        }
        var canonicalPath = contextBase + expectedPath;
        var matched = parsed.pathname === canonicalPath || parsed.pathname === expectedPath;
        if (!matched && allowLegacyJsp) {
            matched = parsed.pathname === canonicalPath + ".jsp" || parsed.pathname === expectedPath + ".jsp";
        }
        if (!matched) {
            return null;
        }
        return {
            pathname: canonicalPath,
            searchParams: parsed.searchParams
        };
    }

    function validateStoredSignatureUrl(raw) {
        if (typeof raw !== "string") {
            return null;
        }
        var trimmed = raw.trim();
        if (!trimmed) {
            return null;
        }
        var legacyPattern = /^([^?#]*)\?source=signature_stored&amp;digitalSignatureId=([0-9]+)(?:&amp;r=([0-9]+))?$/;
        var legacyMatch = legacyPattern.exec(trimmed);
        var candidate = legacyMatch
            ? legacyMatch[1] + "?source=signature_stored&digitalSignatureId=" + legacyMatch[2]
                + (legacyMatch[3] ? "&r=" + legacyMatch[3] : "")
            : trimmed;

        var resolved = normalizeSameOriginUrl(candidate, STORED_IMG_PATH, false);
        if (!resolved) {
            return null;
        }
        var sources = resolved.searchParams.getAll("source");
        if (sources.length !== 1 || sources[0] !== "signature_stored") {
            return null;
        }
        var ids = resolved.searchParams.getAll("digitalSignatureId");
        if (ids.length !== 1 || !/^[1-9][0-9]*$/.test(ids[0])) {
            return null;
        }
        return resolved.pathname
            + "?source=signature_stored&digitalSignatureId=" + ids[0]
            + "&r=" + Date.now();
    }

    function boundDimension(value) {
        if (value == null) {
            return null;
        }
        var text = String(value).trim();
        if (/^[0-9]+%$/.test(text)) {
            return text;
        }
        if (/^[0-9]+$/.test(text)) {
            var px = Number(text);
            if (px >= 1 && px <= MAX_DIMENSION_PX) {
                return String(px);
            }
        }
        return null;
    }

    function parsePositiveId(value) {
        if (value == null) {
            return null;
        }
        var text = String(value).trim();
        return /^[1-9][0-9]*$/.test(text) ? text : null;
    }

    function queryParamFromLocation(name) {
        try {
            return new URL(window.location.href).searchParams.get(name);
        } catch (err) {
            return null;
        }
    }

    function appendPlainNotice(container, message) {
        if (!container) {
            return;
        }
        var notice = document.createElement("span");
        notice.textContent = message;
        container.appendChild(notice);
    }

    function mountPadFrame(targetEl, rawSigUrl, demographicNo, allowLegacyJsp) {
        var resolved = normalizeSameOriginUrl(rawSigUrl, PAD_PATH, allowLegacyJsp);
        if (!resolved) {
            return false;
        }
        var demoId = parsePositiveId(demographicNo);
        if (demoId !== null) {
            resolved.searchParams.set("demographicNo", demoId);
        } else {
            var reqId = resolved.searchParams.get("signatureRequestId");
            if (!reqId || !reqId.trim()) {
                return false;
            }
        }
        var iframe = document.createElement("iframe");
        iframe.id = "signatureFrame";
        iframe.title = "Signature";
        iframe.width = "500";
        iframe.height = "132";
        iframe.src = resolved.pathname + "?" + resolved.searchParams.toString();

        targetEl.replaceChildren(
            document.createTextNode("Signature:"),
            document.createElement("br"),
            iframe
        );
        return true;
    }

    function applyDisplayPosition(displayEl, options) {
        if (!displayEl || !options) {
            return;
        }
        var edges = ["left", "right", "top", "bottom"];
        var hasEdge = false;
        for (var i = 0; i < edges.length; i++) {
            var edge = edges[i];
            if (options[edge] != null && options[edge] !== "") {
                hasEdge = true;
                var rawVal = options[edge];
                displayEl.style[edge] = typeof rawVal === "number" ? rawVal + "px" : String(rawVal);
            }
        }
        if (hasEdge) {
            displayEl.style.position = "absolute";
        }
    }

    function initializeEformMode(options) {
        var lockedSigUrl = contextBase + PAD_PATH + "?inWindow=true&saveToDB=true";
        var widthAttr = boundDimension(options ? options.width : null);
        var heightAttr = boundDimension(options ? options.height : null);

        var demographicNo = options && options.demographicNo != null && String(options.demographicNo).trim() !== ""
            ? String(options.demographicNo).trim()
            : null;
        if (!demographicNo && typeof jQuery !== "undefined") {
            var formDemo = jQuery("[name='efmdemographic_no']").val();
            if (formDemo != null && String(formDemo).trim() !== "") {
                demographicNo = String(formDemo).trim();
            }
        }
        if (!demographicNo) {
            demographicNo = queryParamFromLocation("demographic_no");
        }

        var inputEl = document.querySelector("#signatureInput");
        if (!inputEl) {
            var doNotPrint = document.querySelector(".DoNotPrint");
            if (doNotPrint) {
                inputEl = document.createElement("div");
                inputEl.id = "signatureInput";
                doNotPrint.appendChild(inputEl);
            } else {
                alert("Unable to initialize signatureControl: missing #signatureInput container.");
                return;
            }
        }

        var displayEl = document.querySelector("#signatureDisplay");
        applyDisplayPosition(displayEl, options);

        function renderLockedImage(rawUrl) {
            var safeUrl = validateStoredSignatureUrl(rawUrl);
            var targetDisplay = document.querySelector("#signatureDisplay");
            if (!safeUrl || !targetDisplay) {
                return false;
            }
            var image = document.createElement("img");
            image.src = safeUrl;
            image.alt = "signature";
            if (widthAttr !== null) {
                image.setAttribute("width", widthAttr);
            }
            if (heightAttr !== null) {
                image.setAttribute("height", heightAttr);
            }
            targetDisplay.replaceChildren(image);
            var valueEl = document.querySelector("#signatureValue");
            if (valueEl) {
                valueEl.value = safeUrl;
            }
            return true;
        }

        var existingValueEl = document.querySelector("#signatureValue");
        var existingValue = existingValueEl && existingValueEl.value ? existingValueEl.value.trim() : "";
        if (existingValue !== "") {
            if (!renderLockedImage(existingValue)) {
                appendPlainNotice(document.querySelector("#signatureDisplay"), msgSavedNotShown);
            }
        }

        window.signatureHandler = function (e) {
            if (!e) {
                return;
            }
            if (e.isSave === true) {
                var safeUrl = validateStoredSignatureUrl(e.storedImageUrl);
                if (!safeUrl || !renderLockedImage(safeUrl)) {
                    appendPlainNotice(document.querySelector("#signatureDisplay"), msgNewNotAdded);
                }
            }
        };

        mountPadFrame(inputEl, lockedSigUrl, demographicNo, false);
    }

    function initializeCustomMode(options) {
        if (options.sigHTML == null || options.demographicNo == null) {
            alert("signatureControl.initialize requires sigHTML and demographicNo.");
            return;
        }
        var inputSelector = options.signatureInput || "#signatureInput";
        var displaySelector = options.signatureDisplay || "#signatureDisplay";
        var inputEl = document.querySelector(inputSelector);
        if (!inputEl) {
            return;
        }

        window.isSignatureDirty = false;
        window.isSignatureSaved = false;

        var defaultRefresh = function (e) {
            if (typeof jQuery !== "undefined") {
                jQuery(displaySelector).attr("src", e.storedImageUrl);
            } else {
                var el = document.querySelector(displaySelector);
                if (el) {
                    el.setAttribute("src", e.storedImageUrl);
                }
            }
        };
        var refreshCallback = typeof options.refreshImage === "function"
            ? options.refreshImage
            : defaultRefresh;

        var defaultHandler = function (e) {
            if (!e) {
                return;
            }
            window.isSignatureDirty = Boolean(e.isDirty);
            window.isSignatureSaved = Boolean(e.isSave);
            if (e.isSave === true) {
                var safeUrl = validateStoredSignatureUrl(e.storedImageUrl);
                if (!safeUrl) {
                    appendPlainNotice(document.querySelector(displaySelector) || inputEl, msgNewNotAdded);
                    return;
                }
                var sanitizedEvent = Object.assign({}, e, { storedImageUrl: safeUrl });
                refreshCallback(sanitizedEvent);
            }
        };

        window.signatureHandler = typeof options.signatureHandler === "function"
            ? options.signatureHandler
            : defaultHandler;

        mountPadFrame(inputEl, options.sigHTML, options.demographicNo, true);
    }

    storedSignatureUrl = validateStoredSignatureUrl;
    signatureControl = {
        initialize: function (options) {
            if (options == null || options.eform) {
                initializeEformMode(options);
            } else {
                initializeCustomMode(options);
            }
        }
    };
})();
</c:if>
