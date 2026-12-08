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
    // The deployed context path, for the signature address check below (read through EL, and encoded
    // for the JavaScript string it lands in).
    request.setAttribute("signatureContextPath", request.getContextPath());
    if (props.isEFormSignatureEnabled()) {
    %>

    if (typeof jQuery == "undefined") {
        alert("The signatureControl library requires jQuery. Please ensure that it is loaded first");
    }

    var signaturePadIFrameStart = "Signature:<br/><iframe style=\"width:500px; height:132px;\"id=\"signatureFrame\" src=\"";
    var signaturePadIFrameEnd = "\" ></iframe>";
    // The stored-signature address CARLOS gives a signature (tabletSignature.jsp, EForm.setSignatureCode),
    // with the refresh number the pad adds: this deployment's own context path (exactly as the server
    // reports it, so a context such as /clinic+east is accepted) followed by /imageRenderingServlet, the
    // stored source and a numeric id. A saved value of any other shape, including one under another
    // context path, is not shown.
    var signatureContextPath = "${carlos:forJavaScript(signatureContextPath)}";
    // The text of this context path as a regular expression, every special character taken literally.
    function signatureRegExpText(text) {
        return text.replace(/[.*+?^()|[\]\\{}$]/g, "\\$&");
    }
    var storedSignatureAddress = new RegExp("^" + signatureRegExpText(signatureContextPath)
        + "/imageRenderingServlet\\?source=signature_stored&digitalSignatureId=[0-9]+(?:&r=[0-9]+)?$");
    // Older eForms saved the same address HTML-escaped ("&amp;" for each "&"), which the old page
    // decoded by writing it into markup; the PDF path reads that form too
    // (EFormSignatureViewForPdfGenerationServlet). Only this exact shape is accepted, and only its
    // "&amp;" separators are turned back into "&" before the check above; nothing else is decoded.
    var escapedStoredSignatureAddress = new RegExp("^(" + signatureRegExpText(signatureContextPath)
        + "/imageRenderingServlet\\?source=signature_stored)&amp;(digitalSignatureId=[0-9]+)(?:&amp;(r=[0-9]+))?$");
    var signatureNotShownNote = "${carlos:forJavaScript(signatureNotShownNote)}";
    var signatureNotAddedNote = "${carlos:forJavaScript(signatureNotAddedNote)}";
    // The stored-signature address a saved value stands for, or null when it is not one.
    function storedSignatureAddressOf(value) {
        if (typeof value !== "string") {
            return null;
        }
        if (storedSignatureAddress.test(value)) {
            return value;
        }
        var escaped = escapedStoredSignatureAddress.exec(value);
        if (escaped == null) {
            return null;
        }
        var address = escaped[1] + "&" + escaped[2] + (escaped[3] ? "&" + escaped[3] : "");
        // The pieces can only rebuild a canonical address; checked again so this never depends on that.
        return storedSignatureAddress.test(address) ? address : null;
    }
    // An image size option: a whole number of pixels, or a percentage.
    var signatureImageSize = /^[0-9]+%?$/;
    var signatureControl = {
        initialize: function (options) {
            var element = this;
            // Generating an eform configuration.
            if (typeof options == "undefined" || options == null || options.eform) {
                options = typeof options == "undefined" ? {} : options;
                element.sigHTML = "${carlos:forJavaScript(signatureContextPath)}/signature_pad/tabletSignature?inWindow=true&saveToDB=true&demographicNo=";
                element.signatureDisplay = "#signatureDisplay";
                element.signatureInput = "#signatureInput";
                element.signatureValue = "#signatureValue"
                element.demographicNo = 0; //TODO: Keep on trucking
                element.imgWidth = null;
                element.imgHeight = null;

                var placeholder = jQuery(element.signatureInput);
                if (!placeholder) {
                    if (jQuery(".DoNotPrint")) {
                        placeholder = jQuery("<div id='signatureInput'>&nbsp;</div>");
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
                if (options.width != null && signatureImageSize.test(String(options.width))) {
                    element.imgWidth = String(options.width);
                }
                if (options.height != null && signatureImageSize.test(String(options.height))) {
                    element.imgHeight = String(options.height);
                }

                // Shows the signature at a stored-signature address as an image, its address set as the
                // image source only. Any other value shows a short note instead, so a value that cannot
                // be shown is not mistaken for an unsigned form. Returns the address shown, or null.
                element.showSignature = function (value) {
                    var display = jQuery(element.signatureDisplay);
                    display.empty();
                    var address = storedSignatureAddressOf(value);
                    if (address == null) {
                        display.append(jQuery("<span>").text(signatureNotShownNote));
                        return null;
                    }
                    var image = jQuery("<img>").attr({src: address, alt: "signature"});
                    if (element.imgWidth != null) {
                        image.attr("width", element.imgWidth);
                    }
                    if (element.imgHeight != null) {
                        image.attr("height", element.imgHeight);
                    }
                    display.append(image);
                    return address;
                };

                var savedSignature = jQuery(element.signatureValue).val();
                if (savedSignature != null && "" != savedSignature) {
                    element.showSignature(savedSignature);
                }

                element.refreshImage =
                    function (e) {
                        // The form keeps only an address the check accepts. Otherwise the form's value
                        // and its image stay as they were, and a note says the new signature was not added.
                        var address = storedSignatureAddressOf(e.storedImageUrl + "&r=" + Math.floor(Math.random() * 1001));
                        if (address == null) {
                            jQuery(element.signatureDisplay).append(jQuery("<span>").text(signatureNotAddedNote));
                            return;
                        }
                        element.showSignature(address);
                        jQuery(element.signatureValue).val(address);
                    };

            }
            // Configuring signature pad with user provided settings.
            else {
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
                            jQuery(element.signatureDisplay).attr("src", e.storedImageUrl + "&r=" + Math.floor(Math.random() * 1001));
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
                        element.refreshImage(e);
                    }
                }
                : options.signatureHandler;
            if ($(element.signatureInput)) {
                $(element.signatureInput).html(signaturePadIFrameStart + element.sigHTML + signaturePadIFrameEnd);
            }
            return element;
        }
    };
    <% } %>
