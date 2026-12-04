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
<%--
    The eForm signature control: a script library, served as text/javascript at
    /library/eforms/signatureControl (and at the legacy /library/eforms/signatureControl.jsp, which existing
    eForms embed), that puts the tablet signature pad in a page.

    Features:
    - Empty unless eForm signatures are switched on (CarlosProperties.isEFormSignatureEnabled()).
    - signatureControl.initialize(options) opens /signature_pad/tabletSignature in an iframe inside the
      signature input element, and shows the saved signature in the display element.
    - The pad is opened for one patient only: options.demographicNo, else (for an eForm) the form's own
      #demographicNo input, also when a saved form is reopened; never session state. A patient number that
      is not a whole number from 1 to 2147483647 gets no pad, because a signature saved without its
      patient cannot be previewed or printed. Patientless eForm previews/intake (-1) show an inline
      availability note; malformed patient context still gets an alert.
    - The pad's URL always carries demographicNo and a ModuleType (E_FORM unless the URL already names
      one; an empty one becomes E_FORM too); the upload saves both with the signature and refuses a
      persistent upload with a missing or unknown module.
    - window.signatureHandler(e) receives the pad's events: e.isDirty, and e.isSave with e.storedImageUrl.

    Parameters (the options given to initialize):
    - eform, or no options: the eForm set-up, with #signatureInput, #signatureDisplay and #signatureValue
      (which keeps the saved image's URL). Optional: demographicNo; left, right, top and bottom to place
      the display; width and height for the image.
    - Any other options (a page with its own pad): sigHTML (the pad's URL) and demographicNo are required;
      signatureInput and signatureDisplay are selectors; refreshImage(e) replaces the default refresh.
    - signatureHandler(e), in either set-up, replaces the default event handler.

    @since 2012-08-13
--%>
    <%@ page import="io.github.carlos_emr.CarlosProperties" contentType="text/javascript; charset=UTF-8" pageEncoding="UTF-8"%>

    <%
    CarlosProperties props = CarlosProperties.getInstance();
    if (props.isEFormSignatureEnabled()) {
    %>

    if (typeof jQuery == "undefined") {
        alert("The signatureControl library requires jQuery. Please ensure that it is loaded first");
    }

    var signatureControl = {
        initialize: function (options) {
            var element = this;
            var isEform = typeof options == "undefined" || options == null || options.eform;
            // Generating an eform configuration.
            if (isEform) {
                options = options || {};
                element.sigHTML = "<%= request.getContextPath() %>/signature_pad/tabletSignature?inWindow=true&saveToDB=true&demographicNo=";
                element.signatureDisplay = "#signatureDisplay";
                element.signatureInput = "#signatureInput";
                element.signatureValue = "#signatureValue"
                // Use this eForm's patient, including on saved-form reloads; never session-global state.
                element.demographicNo = options.demographicNo || jQuery('#demographicNo').val();
                element.imgAttributes = "";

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
                if (options.width != null) {
                    element.imgAttributes += options.width != null ? " width='" + options.width + "' " : "";
                }
                if (options.height != null) {
                    element.imgAttributes += options.height != null ? " height='" + options.height + "' " : "";
                }

                if (jQuery(element.signatureValue) && "" != jQuery(element.signatureValue).val()) {
                    jQuery(element.signatureDisplay).html("<img " + element.imgAttributes + " src='" + jQuery(element.signatureValue).val() + "' alt='signature' />");
                }

                element.refreshImage =
                    function (e) {
                        if (jQuery(element.signatureDisplay)) {
                            jQuery(element.signatureDisplay).html("<img " + element.imgAttributes + " src='" + e.storedImageUrl + "&r=" + Math.floor(Math.random() * 1001) + "' alt='signature' />");
                        }
                        if (jQuery(element.signatureValue)) {
                            jQuery(element.signatureValue).val(e.storedImageUrl + "&r=" + Math.floor(Math.random() * 1001));
                        }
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
            if (jQuery(element.signatureInput).length) {
                if (isEform && String(element.demographicNo) === '-1') {
                    jQuery(element.signatureInput).empty().text("Signing is available once this form is saved for a patient.");
                    return element;
                }
                if (!/^[1-9][0-9]*$/.test(String(element.demographicNo)) || Number(element.demographicNo) > 2147483647) {
                    alert("The signature pad could not determine this form's patient. Please reopen the form.");
                    return element;
                }
                // RTL supplies demographicNo separately from sigHTML. Both the patient and module
                // must reach the upload: a row saved with -1/null cannot be previewed or printed.
                var padUrl = new URL(element.sigHTML, document.baseURI);
                padUrl.searchParams.set('demographicNo', element.demographicNo);
                // An absent or blank module is an eForm's (#5141 review): the upload refuses a blank one,
                // which would otherwise save a signature that can never be shown.
                if (!(padUrl.searchParams.get('ModuleType') || '').trim()) padUrl.searchParams.set('ModuleType', 'E_FORM');
                var padFrame = jQuery('<iframe title="Signature pad">').attr({id: 'signatureFrame', src: padUrl.href})
                    .css({width: '500px', height: '132px'});
                jQuery(element.signatureInput).empty().append('Signature:', jQuery('<br>'), padFrame);
            }
            return element;
        }
    };
    <% } %>
