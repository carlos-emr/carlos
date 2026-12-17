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

    <%
    CarlosProperties props = CarlosProperties.getInstance();
    if (props.isEFormSignatureEnabled()) {
    %>

    if (typeof jQuery == "undefined") {
        alert("The signatureControl library requires jQuery. Please ensure that it is loaded first");
    }

    var signatureContext = "<%=io.github.carlos_emr.carlos.utility.SafeEncode.forJavaScript(request.getContextPath())%>";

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

    function storedSignatureUrl(raw) {
        var parsed = signatureUrl(raw, "/imageRenderingServlet");
        if (!parsed) return null;
        var id = parsed.searchParams.get("digitalSignatureId");
        if (!/^[0-9]+$/.test(id) || Number(id) < 1 || Number(id) > 2147483647 ||
            parsed.searchParams.getAll("digitalSignatureId").length !== 1) return null;
        parsed.search = new URLSearchParams({source: "signature_stored", digitalSignatureId: id, r: Date.now()});
        return parsed.pathname + parsed.search;
    }

    // Only a saved pad can carry an OSCAR 19 deployment path. Match it before URL
    // resolution (which collapses dot segments), then rebuild under our own context.
    // Keep this in sync with EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl.
    function savedPadUrl(raw) {
        if (typeof raw !== "string") return null;
        var value = raw.trim();
        var query = value.indexOf("?");
        // The import and render grants match literal ids. Do not let URLSearchParams
        // turn an encoded key or value into an extra signature reference.
        if (query < 0 || /[%#<>"'\s]/.test(value)) return null;
        var path = value.slice(0, query);
        if (path !== signatureContext + "/imageRenderingServlet" &&
            !/^\/(?:(?!\.{1,2}\/)[A-Za-z0-9._~-]+\/)?imageRenderingServlet$/.test(path)) return null;
        return storedSignatureUrl("/imageRenderingServlet" + value.slice(query).replace(/&amp;/g, "&"));
    }

    var signatureControl = {
        initialize: function (options) {
            var element = this;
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
                function displaySignature(url) {
                    var display = document.querySelector(element.signatureDisplay);
                    if (!url || !display) return false;
                    var image = document.createElement("img");
                    image.src = url;
                    image.alt = "signature";
                    ["width", "height"].forEach(function (dimension) {
                        var size = Number(options[dimension]);
                        if (Number.isInteger(size) && size > 0 && size <= 4096) image[dimension] = size;
                    });
                    display.replaceChildren(image);
                    return true;
                }
                element.refreshImage = function (event) {
                    var url = storedSignatureUrl(event.storedImageUrl);
                    if (displaySignature(url)) jQuery(element.signatureValue).val(url);
                };
                // Opening a signed form must not replace its evidence. Only a new capture changes the field.
                displaySignature(savedPadUrl(jQuery(element.signatureValue).val()));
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
