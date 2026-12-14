<%--

    Copyright (c) 2008-2012 Indivica Inc.

    This software is made available under the terms of the
    GNU General Public License, Version 2, 1991 (GPLv2).
    License details are available via "indivica.ca/gplv2"
    and "gnu.org/licenses/gpl-2.0.html".


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
    <%@ page import="io.github.carlos_emr.CarlosProperties" contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8"%>
    <%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
    <%@ taglib uri="jakarta.tags.fmt" prefix="fmt"%>
    <%@ taglib uri="carlos" prefix="carlos"%>
    <%-- Purpose: the eForm signature library. It opens the signature pad in a frame, shows a saved
         signature when an eForm opens and the new one after the pad saves, and keeps the stored-signature
         address in the form's value. Parameters: none; eForms call signatureControl.initialize(options).
         @since 2012-08-13

         Served as text/javascript, but still a JSP: the notes below resolve from the user's locale
         and are written through carlos:forJavaScript, because they land inside JS string literals. --%>
    <fmt:setLocale value="<%= LocaleUtils.resolveBundleLocale(request) %>"/>
    <fmt:setBundle basename="oscarResources"/>
    <fmt:message key="tabletSignature.msgSavedSignatureNotShown" var="signatureNotShownNote"/>
    <fmt:message key="tabletSignature.msgNewSignatureNotAdded" var="signatureNotAddedNote"/>

    <%
    CarlosProperties props = CarlosProperties.getInstance();
    if (props.isEFormSignatureEnabled()) {
    %>

    if (typeof jQuery == "undefined") {
        alert("The signatureControl library requires jQuery. Please ensure that it is loaded first");
    }

    var signatureContext = "<%=io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript(request.getContextPath())%>";
    var signatureNotShownNote = "${carlos:forJavaScript(signatureNotShownNote)}";
    var signatureNotAddedNote = "${carlos:forJavaScript(signatureNotAddedNote)}";

    function signatureUrl(raw, path) {
        if (typeof raw !== "string" || !raw.trim()) return null;
        try {
            var url = new URL(raw, window.location.href);
            if (url.origin !== window.location.origin || !/^https?:$/.test(url.protocol) ||
                url.username || url.password || url.hash ||
                (url.pathname !== signatureContext + path && url.pathname !== path)) return null;
            url.pathname = signatureContext + path;
            return url;
        } catch (invalid) {
            return null;
        }
    }

    // Older eForms saved a stored-signature address HTML-escaped ("&amp;" for each "&"), which the PDF
    // path reads too. Only that exact shape is unescaped, and the result is checked like any other
    // address; nothing else is decoded.
    function unescapedSignatureAddress(raw) {
        var escaped = typeof raw === "string" &&
            /^([^&]*\?source=signature_stored)&amp;(digitalSignatureId=[0-9]+)(?:&amp;(r=[0-9]+))?$/.exec(raw);
        return escaped ? escaped[1] + "&" + escaped[2] + (escaped[3] ? "&" + escaped[3] : "") : raw;
    }

    function storedSignatureUrl(raw) {
        var parsed = signatureUrl(unescapedSignatureAddress(raw), "/imageRenderingServlet");
        if (!parsed || parsed.searchParams.get("source") !== "signature_stored") return null;
        var id = parsed.searchParams.get("digitalSignatureId");
        if (!/^[1-9][0-9]*$/.test(id) || parsed.searchParams.getAll("digitalSignatureId").length !== 1) return null;
        parsed.search = new URLSearchParams({source: "signature_stored", digitalSignatureId: id, r: Date.now()});
        return parsed.pathname + parsed.search;
    }

    // An image size option: a percentage, or a whole number of pixels up to 4096.
    function signatureImageSize(option) {
        var size = String(option);
        if (/^[0-9]+%$/.test(size)) return size;
        return /^[0-9]+$/.test(size) && Number(size) > 0 && Number(size) <= 4096 ? size : null;
    }

    var signatureControl = {
        initialize: function (options) {
            var element = this;
            var noteNotAdded = null;
            // Generating an eform configuration.
            if (typeof options == "undefined" || options == null || options.eform) {
                options = options || {};
                element.sigHTML = signatureContext + "/signature_pad/tabletSignature?inWindow=true&saveToDB=true";
                element.signatureDisplay = "#signatureDisplay";
                element.signatureInput = "#signatureInput";
                element.signatureValue = "#signatureValue"
                element.demographicNo = options.demographicNo || jQuery("[name='efmdemographic_no']").val()
                    || new URL(window.location.href).searchParams.get("demographic_no");

                var placeholder = jQuery(element.signatureInput);
                if (!placeholder.length) {
                    if (jQuery(".DoNotPrint").length) {
                        placeholder = document.createElement("div");
                        placeholder.id = "signatureInput";
                        jQuery(".DoNotPrint").append(placeholder);
                    } else {
                        alert("Missing placeholder please ensure a div with the id signatureInput or a div with class DoNotPrint exists on the page .");
                        return;
                    }
                }

                if (options.left != null) {
                    jQuery(element.signatureDisplay).css("position", "absolute");
                    jQuery(element.signatureDisplay).css("left", options.left);
                }
                if (options.right != null) {
                    jQuery(element.signatureDisplay).css("position", "absolute");
                    jQuery(element.signatureDisplay).css("right", options.right);
                }
                if (options.top != null) {
                    jQuery(element.signatureDisplay).css("position", "absolute");
                    jQuery(element.signatureDisplay).css("top", options.top);
                }
                if (options.bottom != null) {
                    jQuery(element.signatureDisplay).css("position", "absolute");
                    jQuery(element.signatureDisplay).css("bottom", options.bottom);
                }
                // A short note in the signature area, so that a signature which cannot be shown is not
                // mistaken for an unsigned form.
                var addNote = function (text) {
                    var display = document.querySelector(element.signatureDisplay);
                    if (!display) return;
                    var note = document.createElement("span");
                    note.textContent = text;
                    display.appendChild(note);
                };
                // Shows the signature at a stored-signature address as an image, its address set as the
                // image source only, and keeps that address in the form. Any other value is left as it is.
                element.refreshImage = function (event) {
                    var url = storedSignatureUrl(event.storedImageUrl);
                    var display = document.querySelector(element.signatureDisplay);
                    if (!url || !display) return false;
                    var image = document.createElement("img");
                    image.src = url;
                    image.alt = "signature";
                    ["width", "height"].forEach(function (dimension) {
                        var size = signatureImageSize(options[dimension]);
                        if (size !== null) image.setAttribute(dimension, size);
                    });
                    display.replaceChildren(image);
                    jQuery(element.signatureValue).val(url);
                    return true;
                };
                var savedSignature = jQuery(element.signatureValue).val();
                if (savedSignature && !element.refreshImage({storedImageUrl: savedSignature})) {
                    addNote(signatureNotShownNote);
                }
                // After a pad save the check refuses, the earlier value and image stay as they were.
                noteNotAdded = function () {
                    addNote(signatureNotAddedNote);
                };
            } else {
                if (options.sigHTML == null) {
                    alert("Error, missing url for tabletSignature.jsp");
                    return;
                }
                if (options.demographicNo == null) {
                    alert("Error, missing demographic number.");
                    return;
                }
                element.sigHTML = options.sigHTML;
                element.signatureDisplay = options.signatureDisplay;
                element.signatureInput = options.signatureInput;
                element.demographicNo = options.demographicNo;
                element.isSignatureDirty = false;
                element.isSignatureSaved = false;
                element.refreshImage = options.refreshImage == null
                    ? function (e) {
                        if (jQuery(element.signatureDisplay)) {
                            var source = storedSignatureUrl(e.storedImageUrl);
                            if (source) jQuery(element.signatureDisplay).attr("src", source);
                        }
                    } : options.refreshImage;
            }

            // Inserting a hook into the window that the signature pad will
            // use to inform us when the signature's state has changed.
            window.signatureHandler = options.signatureHandler == null
                ? function (e) {
                    element.isSignatureDirty = e.isDirty;
                    element.isSignatureSaved = e.isSave;
                    if (e.isSave) {
                        var url = storedSignatureUrl(e.storedImageUrl);
                        if (url) element.refreshImage(Object.assign({}, e, {storedImageUrl: url}));
                        else if (noteNotAdded) noteNotAdded();
                    }
                }
                : options.signatureHandler;
            var target = document.querySelector(element.signatureInput);
            var pad = signatureUrl(element.sigHTML, "/signature_pad/tabletSignature");
            if (target && pad) {
                if (/^[1-9][0-9]*$/.test(element.demographicNo)) {
                    pad.searchParams.set("demographicNo", element.demographicNo);
                } else if (!pad.searchParams.has("signatureRequestId")) {
                    return element;
                }
                var frame = document.createElement("iframe");
                frame.id = "signatureFrame";
                frame.title = "Signature";
                frame.width = 500;
                frame.height = 132;
                frame.src = pad.href;
                target.replaceChildren(document.createTextNode("Signature:"), document.createElement("br"), frame);
            }
            return element;
        }
    };
    <% } %>
