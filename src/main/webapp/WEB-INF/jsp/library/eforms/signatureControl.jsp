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
<%@ page contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${bundleLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="tabletSignature.msgSavedSignatureNotShown" var="signatureNotShownNote"/>
<fmt:message key="tabletSignature.msgNewSignatureNotAdded" var="signatureNotAddedNote"/>
<c:if test="${eformSignatureEnabled}">
if (typeof jQuery == "undefined") {
    alert("The signatureControl library requires jQuery. Please ensure that it is loaded first");
}

var signatureContext = "${carlos:forJavaScript(pageContext.request.contextPath)}";
var signatureNotShownNote = "${carlos:forJavaScript(signatureNotShownNote)}";
var signatureNotAddedNote = "${carlos:forJavaScript(signatureNotAddedNote)}";

function signatureUrl(raw, path) {
    if (typeof raw !== "string") {
        return null;
    }
    var trimmed = raw.trim();
    if (trimmed.length === 0 || trimmed.indexOf("#") !== -1) {
        return null;
    }
    var parsed;
    try {
        parsed = new URL(trimmed, window.location.href);
    } catch (e) {
        return null;
    }
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
        return null;
    }
    if (parsed.origin !== window.location.origin) {
        return null;
    }
    if (parsed.username !== "" || parsed.password !== "" || parsed.hash !== "") {
        return null;
    }
    var canonicalPath = signatureContext + path;
    if (parsed.pathname !== canonicalPath && parsed.pathname !== path) {
        return null;
    }
    parsed.pathname = canonicalPath;
    return parsed;
}

function unescapedSignatureAddress(raw) {
    if (typeof raw !== "string") {
        return raw;
    }
    var trimmed = raw.trim();
    var match = trimmed.match(/^([^&]*\?source=signature_stored)&amp;(digitalSignatureId=[0-9]+)(?:&amp;(r=[0-9]+))?$/);
    if (!match) {
        return raw;
    }
    return match[1] + "&" + match[2] + (match[3] ? "&" + match[3] : "");
}

function storedSignatureUrl(raw) {
    var parsed = signatureUrl(unescapedSignatureAddress(raw), "/imageRenderingServlet");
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
    var canonical = new URLSearchParams();
    canonical.set("source", "signature_stored");
    canonical.set("digitalSignatureId", ids[0]);
    canonical.set("r", String(Date.now()));
    parsed.search = canonical.toString();
    return parsed.pathname + parsed.search;
}

function signatureImageSize(option) {
    if (option == null) {
        return null;
    }
    var text = String(option).trim();
    if (/^[0-9]+%$/.test(text)) {
        return text;
    }
    if (/^[0-9]+$/.test(text)) {
        var numeric = parseInt(text, 10);
        if (numeric >= 1 && numeric <= 4096) {
            return String(numeric);
        }
    }
    return null;
}

function appendSignatureNote(displayEl, message) {
    if (!displayEl || !message) {
        return;
    }
    var existing = displayEl.querySelector(".carlos-signature-note");
    if (existing) {
        existing.textContent = message;
        return;
    }
    var note = document.createElement("span");
    note.className = "carlos-signature-note";
    note.textContent = message;
    displayEl.appendChild(note);
}

var signatureControl = {
    initialize: function (options) {
        var element = this;
        element.isSignatureDirty = false;
        element.isSignatureSaved = false;

        if (options == null || options.eform) {
            options = options || {};
            element.eform = true;
            element.sigHTML = options.sigHTML
                || (signatureContext + "/signature_pad/tabletSignature?inWindow=true&saveToDB=true");
            element.signatureDisplay = options.signatureDisplay || "#signatureDisplay";
            element.signatureInput = options.signatureInput || "#signatureInput";
            element.signatureValue = options.signatureValue || "#signatureValue";
            element.width = options.width;
            element.height = options.height;

            var demoNo = options.demographicNo;
            if (demoNo == null || String(demoNo).trim() === "") {
                var efmDemo = jQuery("[name='efmdemographic_no']").val();
                if (efmDemo != null && String(efmDemo).trim() !== "") {
                    demoNo = efmDemo;
                } else {
                    try {
                        demoNo = new URL(window.location.href).searchParams.get("demographic_no") || "";
                    } catch (e) {
                        demoNo = "";
                    }
                }
            }
            element.demographicNo = demoNo;

            if (jQuery(element.signatureInput).length === 0) {
                var $doNotPrint = jQuery(".DoNotPrint");
                if ($doNotPrint.length > 0) {
                    var inputContainer = document.createElement("div");
                    inputContainer.id = "signatureInput";
                    $doNotPrint.first().append(inputContainer);
                    element.signatureInput = "#signatureInput";
                } else {
                    alert("Unable to find signatureInput container.");
                    return element;
                }
            }

            var $display = jQuery(element.signatureDisplay);
            if (options.left != null || options.right != null || options.top != null || options.bottom != null) {
                $display.css("position", "absolute");
                if (options.left != null) {
                    $display.css("left", options.left);
                }
                if (options.right != null) {
                    $display.css("right", options.right);
                }
                if (options.top != null) {
                    $display.css("top", options.top);
                }
                if (options.bottom != null) {
                    $display.css("bottom", options.bottom);
                }
            }

            element.refreshImage = options.refreshImage || function (e) {
                var url = storedSignatureUrl(e && e.storedImageUrl);
                if (!url) {
                    return false;
                }
                var displayEl = jQuery(element.signatureDisplay).get(0);
                if (!displayEl) {
                    return false;
                }
                var image = document.createElement("img");
                image.src = url;
                image.alt = "signature";
                var widthAttr = signatureImageSize(element.width);
                if (widthAttr !== null) {
                    image.setAttribute("width", widthAttr);
                }
                var heightAttr = signatureImageSize(element.height);
                if (heightAttr !== null) {
                    image.setAttribute("height", heightAttr);
                }
                displayEl.replaceChildren(image);
                jQuery(element.signatureValue).val(url);
                return true;
            };

            var existingVal = jQuery(element.signatureValue).val();
            if (typeof existingVal === "string" && existingVal.trim().length > 0) {
                if (element.refreshImage({ storedImageUrl: existingVal }) === false) {
                    appendSignatureNote(jQuery(element.signatureDisplay).get(0), signatureNotShownNote);
                }
            }

            window.signatureHandler = options.signatureHandler || function (e) {
                if (!e) {
                    return;
                }
                element.isSignatureDirty = !!e.isDirty;
                element.isSignatureSaved = !!e.isSave;
                if (e.isSave) {
                    var validated = storedSignatureUrl(e.storedImageUrl);
                    if (!validated || element.refreshImage({
                        target: e.target,
                        isSave: e.isSave,
                        isDirty: e.isDirty,
                        requestIdKey: e.requestIdKey,
                        previewImageUrl: e.previewImageUrl,
                        storedImageUrl: validated
                    }) === false) {
                        appendSignatureNote(jQuery(element.signatureDisplay).get(0), signatureNotAddedNote);
                    }
                }
            };
        } else {
            if (options.sigHTML == null) {
                alert("Error: sigHTML parameter is required.");
                return element;
            }
            if (options.demographicNo == null) {
                alert("Error: demographicNo parameter is required.");
                return element;
            }
            element.eform = false;
            element.sigHTML = options.sigHTML;
            element.demographicNo = options.demographicNo;
            element.signatureDisplay = options.signatureDisplay || "#signatureDisplay";
            element.signatureInput = options.signatureInput || "#signatureInput";
            element.signatureValue = options.signatureValue || "#signatureValue";
            element.refreshImage = options.refreshImage || function (e) {
                var url = storedSignatureUrl(e && e.storedImageUrl);
                if (!url) {
                    return false;
                }
                jQuery(element.signatureDisplay).attr("src", url);
                return true;
            };
            window.signatureHandler = options.signatureHandler || function (e) {
                if (!e) {
                    return;
                }
                element.isSignatureDirty = !!e.isDirty;
                element.isSignatureSaved = !!e.isSave;
                if (e.isSave) {
                    element.refreshImage(e);
                }
            };
        }

        var padUrl = signatureUrl(element.sigHTML, "/signature_pad/tabletSignature");
        if (!padUrl) {
            return element;
        }
        var demoText = element.demographicNo == null ? "" : String(element.demographicNo).trim();
        if (/^[1-9][0-9]*$/.test(demoText)) {
            padUrl.searchParams.set("demographicNo", demoText);
        } else if (!padUrl.searchParams.get("signatureRequestId")) {
            return element;
        }

        var target = jQuery(element.signatureInput).get(0);
        if (target) {
            var iframe = document.createElement("iframe");
            iframe.id = "signatureFrame";
            iframe.title = "Signature";
            iframe.width = "500";
            iframe.height = "132";
            iframe.src = padUrl.pathname + padUrl.search;
            target.replaceChildren(
                document.createTextNode("Signature:"),
                document.createElement("br"),
                iframe
            );
        }

        return element;
    }
};
</c:if>
