<%--

    Copyright (c) 2012-2018. CloudPractice Inc. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    CloudPractice Inc.
    Victoria, British Columbia
    Canada

--%>
<%--
    Visual eForm Editor — CARLOS EMR

    Purpose: Drag-and-drop visual editor for creating and editing eForm templates.
    Supports both standalone mode (for testing without a server) and integrated mode
    (with full CARLOS REST API connectivity for loading, saving, and updating eForms).

    Features:
    - Visual drag-and-drop form builder with text boxes, checkboxes, labels, shapes, images, and signatures
    - Background image support from the configured eForm image directory
    - Database tag insertion for dynamic patient/provider data binding
    - Multi-page eForm support with configurable page dimensions (portrait, landscape, custom)
    - Import/export of eForm HTML files
    - eForm function attachment (submit, print, fax, tickler, calendar)
    - Snap guides and ruler marks for precise element alignment
    - i18n support for 5 locales (EN, FR, ES, PL, pt_BR)

    Security: Requires eForm library write privilege.
    REST endpoints: /ws/rs/eform (single), /ws/rs/eforms (listings)

    @since 2026-03-13
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<!-- Eform Generator 0.2.080 -->
<!--
The origional 2852 line generator was penned by Robert Martin for OSCAR Host
This generator incorperates numerous innovations from the OSCAR community
with particular mention of Stan Hurwitz
Peter Hutten-Czapski has reworked large parts of the code and ported it to OSCAR 19
... and now CARLOS
-->
<!--
version 0.2.059 changed CSS styling, added Tickler control, fixed radio when there is more than one grouping
version 0.2.071 reworking foreign eform import
version 0.2.072 added funtions to set Subject
                first test port to OSCAR 19
version 0.2.073 multiple bugfixes
version 0.2.074 rewritten UI for adding functions
version 0.2.075 improved speed of loading by making a function asynchronous
version 0.2.076 fixed BNK.png
version 0.2.077 now converts checkboxes to xBoxes
version 0.2.078 fixed datepicker, and wet signature print/pdf
version 0.2.079 support for converting checkboxes that are checked
version 0.2.080 fixed BNK.png again for export
-->
<!--
FOR STAND ALONE USE
-->
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta content="text/html; charset=UTF-8" http-equiv="Content-Type">
    <title><fmt:message key="eform.visual.editor.title"/></title>


    <!-- jQuery and UI -->
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:stylesheet href="/css/eform/visualEformEditor.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/js/eform/jqueryUiBackCompat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/signature_pad.min.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/eform/visualEformEditor.js" defer="defer"/>
    <c:if test="${page.pdfImportEnabled}">
        <carlos:stylesheet href="/library/eforms/pdf/editor.css"/>
        <carlos:script src="/library/eforms/pdf/boot.js" type="module"/>
    </c:if>
    <style id="allno_style" class="toSource">

        .all-no-button1 {
            background: white;
            border: 7px solid #0000;
            padding-right: 45px;
            padding-bottom: 8px;
            padding-left: 5px;
            display: inline-block;
            border-radius: 100px;
			margin: 10px;
        }
    </style>
    <style id="sidenav_style" class="toSource">
        /* Float Box */
       body {
            font-family: "Lato", sans-serif;
        }

        .sidenav {
            height: 100%;
            width: 0;
            position: fixed;
            z-index: 1;
            top: 0;
            right: 0;
            background-color: #9ef3fa;
            overflow-x: hidden;
            transition: 0.5s;
            padding-top: 60px;
        }

        .sidenav a {
            padding: 8px 8px 8px 32px;
            text-decoration: none;
            font-size: 18px;
            color: #818181;
            display: block;
            transition: 0.3s;
        }

        .sidenav a:hover {
            color: #011;
        }

        .sidenav .closebtn {
            position: absolute;
            top: 0;
            right: 25px;
            font-size: 36px;
            margin-left: 50px;
        }

        .sidenav {
            padding-top: 15px;
        }

        .sidenav a {
            font-size: 18px;
        }
        /* END Float Box */
    </style>
    <style id="eform_style" class="toSource">

        /* base style for pages */
        .page_container {
            position: relative;
            background: #ffffff;
            float: left;
            border: solid 0;
            margin: 0;
        }

        /* div containing form input elements */
        .input_elements {
            position: absolute;
            top: 0;
            left: 0;
            font-size: 14px; /*2020-Sep-24 Input box text size*/
            width: 100%;
            height: 100%;
        }

        /* base styling for input wrapper divs */
        .gen-widget {
            display: inline-block;
            text-align: left;
            vertical-align: top;
            background: transparent;
            border: 0;
        }

        /* style wrapped input elements */
        .gen-widget input,
        textarea {
            position: absolute;
            display: inline-block;
            text-align: left;
            font-weight: normal;
            font-size: 14px; /*2020-Sep-24 TextArea Text size*/
            font-family: 'Helvetica', 'Arial', sans-serif;
            background: transparent;
            color: #000000;
            border: 1px solid #d2d2d2;
            padding: 0;
            width: 100%;
            height: 100%;
            z-index: 10;
            margin: 0;
        }

        /* remove firefox webkit so that checkboxes are resizable */
        .gen-widget input[type=checkbox] {
            -moz-appearance: none;
        }

        /* define other */
        .noborder {
            border-color: transparent !important;
        }

        /* print only styling */
        @media print {
            .DoNotPrint {
                display: none;
            }

            ::-webkit-input-placeholder { /* WebKit browsers */
                color: transparent;
            }

            ::-moz-placeholder { /* Mozilla Firefox 19+ */
                color: transparent;
            }

            .noborderPrint {
                border-color: transparent !important;
            }

            .page_container {
                page-break-after: always;
            }
        }

		label {
			font-family: 'Helvetica', 'Arial', sans-serif;
		}

        /* define label styling (only used by generated labels) */
        .label-style_1 {
            color: #000000;
            font-size: 12px;
            font-weight: normal;
            font-family: Verdana, Arial, sans-serif;
        }


	</style>
    <style id="radio_style" class="toSource">
	    [class^="only-one-radio"] {
            height: 12px;
            width: 12px;
            font-size: 12px;
            border: 1px solid #000000;
            cursor: pointer;
            font-weight: bold;
            text-align: center;
            background: pink;
        }

        .only-one-radio input {
            background: pink;
            text-align: center;
            font-weight: bold;
            font-size: 16px;
            border: 1px solid black;
            cursor: pointer;
            /*Rounds- delete comment if preferred */
            -webkit-border-radius: 12px; -moz-border-radius: 12px; border-radius: 10px;
        }

        .only-one-radio input:focus {
            outline: none;
            color: transparent;
            text-shadow: 0 0 0 #000;
        }

		/* print only styling */
        @media print {
            .only-one-radio input {
				background: white;
				border: 1px solid black;
            }
        }
    </style>
    <style id="xbox_style" class="toSource">
        /* define xbox styling */
        .gen-xBox input {
            background: aquamarine;
            text-align: center;
            font-weight: bold;
            font-size: 16px;
            border: 1px solid black;
            cursor: pointer;
        }

        .gen-xBox input:focus {
            outline: none;
            color: transparent;
            text-shadow: 0 0 0 #000;
        }
        /* print only styling */
        @media print {
            .gen-xBox input {
				background: white;
				border: 1px solid black;
            }
        }
    </style>
    <style id="eform_style_shapes" class="toSource">
        /* define shape styling
		 * can be safely removed if shapes are not used */
        .circle {
            border-radius: 50%;
            width: 100%;
            height: 100%;
            background: #FFFFFF;
            border: 1px solid black;
        }

        .square {
            border-radius: 0;
            background: #FFFFFF;
            border: 1px solid black;
        }

        .square-rounded {
            border-radius: 15%;
            background: #FFFFFF;
            border: 1px solid black;
        }
    </style>
    <style id="stamp_style" class="toSource">
	    .signatureStamp {
            background-color: #efefef;
            opacity: 0.6;
        }
        /* print only styling */
        @media print {
            .signatureStamp {
                background-color: transparent;
            }
        }
	</style>
    <style id="eform_style_signature" class="toSource">
        /* signature pad styling */
        .signaturePad {
            background-color: #efefef;
            opacity: 0.6;
        }

        .signaturePad canvas {
            position: absolute;
            width: 100%;
            height: 100%;
        }

        .signaturePad .canvas_frame {
            position: relative;
            width: 100%;
            height: 100%;
        }

        .signaturePad .clearBtn {
            position: relative;
            float: right;
            padding: 1px;
            line-height: 1em;
            font-size: 14px;
            font-family: monospace;
            text-align: center;
        }

        .signaturePad .clearBtn:active {
            color: red;
        }

        .signaturePad .signature_image {
            display: inline-block;
            position: absolute;
        }

        /* print only styling */
        @media print {
            .signaturePad {
                background-color: transparent;
                opacity: 1;
            }

            .signaturePad canvas {
                /* always hide canvas for printing. print image instead */
                display: none !important;
            }

            .signature_image {
                /* always show signature image when printing */
                display: inline-block !important;
            }
        }
    </style>

    <script type="text/plain" id="eform_head_jquery_template" class="toSource"><script src='../library/jquery/jquery-3.7.1.min.js'><\/script><script>window.jQuery || document.write("\x3cscript src='../library/jquery/jquery-3.6.4.min.js'\x3e\x3c\/script\x3e");<\/script><script>window.jQuery || document.write("\x3cscript src='../js/jquery-1.12.3.js'\x3e\x3c\/script\x3e");<\/script><script>window.jQuery || document.write("\x3cscript src='https://code.jquery.com/jquery-3.6.4.min.js' integrity='sha256-oP6HI9z1XaZNBrJURtCoUT5SUnxFr8s3BzRl+cbzUq8=' crossorigin='anonymous'\x3e\x3c\/script\x3e");<\/script></script>
    <script type="text/plain" id="eform_head_date_template" class="toSource"><link rel='stylesheet' href='../share/calendar/calendar.css'><script src='../share/calendar/calendar.js'><\/script><script src='../share/calendar/lang/calendar-en.js'><\/script><script src='../share/calendar/calendar-setup.js'><\/script></script>
    <script type="text/plain" id="eform_head_fax_template" class="toSource"><script src='${"$"}{oscar_javascript_path}eforms/printControl.js'><\/script><script src='${"$"}{oscar_javascript_path}eforms/faxControl.js'><\/script></script>
    <script type="text/plain" id="eform_head_signature_template" class="toSource"><script src='${"$"}{oscar_image_path}signature_pad.min.js'><\/script></script>
    <script type="text/plain" id="eform_script_open_tag" class="toSource"><script></script>
    <script type="text/plain" id="eform_body_open_template" class="toSource"><\/script></head><body onload='focusAll();{{LOAD_FUNCTIONS}}'></script>
    <script type="text/plain" id="eform_sidebar_template" class="toSource"><iframe src='${"$"}{oscar_image_path}SideBarTemplate.html' id='mySidenavGen2' class='sidenav DoNotPrint' style='margin-top:-60px;margin-left:-100px;height:600px'></iframe></script>
    <script type="text/plain" id="eform_bottom_buttons_template" class="toSource"><div id="BottomButtons" class="DoNotPrint">
	<label for="subject">Subject:</label>
	<input id="subject" name="subject" style="width: 220px;" type="text">
	<input id="SubmitButton" name="SubmitButton" onclick="onEformSubmit();" type="button" value="Submit">
	<input id="PrintButton" name="PrintButton" onclick="onEformPrint()" type="button" value="Print">
	<input id="PrintSubmitButton" name="PrintSubmitButton" onclick="onEformPrintSubmit();" type="button" value="Print &amp; Submit">
</div>
</script>

    <script type="text/plain" id="link_script" class="toSource">

        /** This function is called on mouseover for linked xboxes and show them as yellow */
        function LinkXBoxfunctionMouseover(e) {
            var res = "LinkedTo-" + e.id + "-"
            var x = '[title*="' + res + '"]'
            var valAll = document.querySelectorAll(x)

            for (i = 0; i < valAll.length; i++) {
                $(valAll[i]).css('background-color', 'yellow')
            }
        }

        /** This function is called on mouseout for linked xboxes to remove the background */
        function LinkXBoxfunctionMouseout(e) {
            var res = "LinkedTo-" + e.id + "-"
            var x = '[title*="' + res + '"]'
            var valAll = document.querySelectorAll(x)

            for (i = 0; i < valAll.length; i++) {
                $(valAll[i]).css('background-color', '')
            }
        }
    </script>

    <script type="text/plain" id="signature_script" class="toSource">

        /**
         * Validates image src URLs using an allowlist to prevent XSS via dangerous URI schemes
         * (javascript:, data:text/html, etc.). Allows relative paths, http(s) URLs,
         * data:image/ URIs (used by signature pads), and simple filenames.
         */
        function isValidImageSrc(url) {
            if (!url || typeof url !== 'string') return false;
            if (/^(\/(?!\/)|\.\/|\.\.\/)/.test(url)) return true;
            if (/^https?:\/\//i.test(url)) return true;
            if (/^data:image\//i.test(url)) return true;
            if (/^[\w][\w.\- ]*$/.test(url)) return true; // simple filename
            console.error('isValidImageSrc: rejected URL:', url.substring(0, 50));
            return false;
        }

        /** this function is run on page load to make signature pads work. */
        $(function() {
            $(".signaturePad").each(function() {
                var $this = $(this);
                var $canvasFrame = $this.children(".canvas_frame");
                var $clearBtn = $this.children(".clearBtn");
                var canvas = $canvasFrame.children("canvas").get(0);
                var $data = $canvasFrame.children(".signature_data");
                var src = $data.val();
                // the image is needed even when signature pads are loaded for printing/faxing
                var $img = null;
                if (src && src.length > 0 && isValidImageSrc(src)) {
                    $img = $("<img>", {
                        src: src,
                        alt: "signature",
                        class: "signature_image"
                    });
                    $img.appendTo($canvasFrame);
                } else if (src && src.length > 0) {
                    $canvasFrame.append($("<div>").text("Signature could not be displayed").css({color: 'red', fontSize: '0.8em', padding: '4px'}));
                }

                // if signature pad loaded correctly and eform viewed on screen
                /* NOTE: media type does not currently work in wkhtmltopdf
                 See https://github.com/wkhtmltopdf/wkhtmltopdf/issues/1737 */
                if (typeof SignaturePad !== 'undefined' && window.matchMedia("screen").matches) {
                    console.info("editable signature pad initializing ");
                    if ($img) $img.hide();
                    var updateSlaveSignature = function(src_canvas, dest_canvas) {
                        // write to the destination with image scaling
                        var dest_context = dest_canvas.getContext("2d");
                        dest_context.clearRect(0, 0, dest_canvas.width, dest_canvas.height);
                        dest_context.drawImage(src_canvas, 0, 0, dest_canvas.width, dest_canvas.height);
                    };
                    // initialize the signature pad
                    var signPad = new SignaturePad(canvas, {
                        minWidth: 1,
                        maxWidth: 2,
                        onEnd: function() {
                            $this.trigger("signatureChange");
                        }
                    });
                    // load the image data to the canvas ofter initialization
                    if (src != null && src != "") {
                        signPad.fromDataURL(src);
                    }
                    // define a custom update trigger action. this allows the eform to store the signature.
                    $this.on("signatureChange", function() {
                        var dataUrl = signPad.toDataURL();
                        $data.val(dataUrl);
                        if (!$img) {
                            $img = $("<img>", { src: dataUrl, alt: "signature", class: "signature_image" });
                            $img.appendTo($canvasFrame).hide();
                        } else {
                            $img.prop('src', dataUrl);
                        }
                        if ($this.attr('slaveSigPad')) {
                            var $slavePad = $("#" + $this.attr('slaveSigPad')); // get slave pad by id
                            updateSlaveSignature(canvas, $slavePad.find("canvas").get(0));
                            $slavePad.trigger("signatureChange"); // be careful of infinite loops
                        }
                        return false;
                    });
                    // init the clear button
                    $clearBtn.on('click', function() {
                        signPad.clear();
                        $this.trigger("signatureChange");
                        return false;
                    });
                }
                // not using the canvas, show signature as an image instead.
                else {
                    console.info("static signature pad initializing");
                    if ($img) $img.show();
                }
            });
        });
    </script>

	<script type="text/plain" id="stamp_script" class="toSource">
    <!-- functions to support signature stamps -->

        function getBlankSignatureStampSrc(){
            return runStandaloneVersion ? "BNK.png" : OSCAR_DISPLAY_IMG_SRC + "BNK.png";
        }

        function getSignatureStampPreviewSrc(){
            return runStandaloneVersion ? getBlankSignatureStampSrc() : OSCAR_PROVIDER_SIGNATURE_IMG_SRC;
        }

        /** this function toggles visibility of the individual stamp. */
        function toggleMe(el){
	        if (el.src.indexOf("BNK.png")>-1){
		        sign(el);
	        } else {
		        el.src = getBlankSignatureStampSrc();
	        }
        }
        /** this function stamp by delegation model */
        function sign(el){
	        var provNum = '';
			if (!document.getElementById('user_ohip_no')) { return; }
	        var userBillingNo = document.getElementById('user_ohip_no').value;
	        if (parseInt(userBillingNo) > 100) {
		        // then a valid billing number so use the current user id
		        provNum = document.getElementById('user_id').value;
		        if (provNum != document.getElementById('doctor_no').value && !!document.getElementById('doctor')) {
			        document.getElementById('doctor').value=document.getElementById('CurrentUserName').value + ' CC: ' + document.getElementById('doctor').value;
		        }
	        } else {
		        provNum = document.getElementById('doctor_no').value;
	        }
			if ( provNum.length > 0 ) {
				el.src = '../eform/displayImage?imagefile=consult_sig_'+provNum+'.png';
			}
        }

        /** this function initialises each stamp */
        function signForm(){
            var els = document.getElementsByClassName( "stamp" );
            Array.prototype.forEach.call(els, function(el) {
                sign(el);
            });
        }
    </script>

    <script type="text/plain" id="faxno_script" class="toSource">

        /** this function is run on page load to load a defined fax number. */
        function setFaxNo(){
            if (document.getElementById("fax_no")) {
                if (document.getElementById("fax_no").value.length >1 ) {
                    setTimeout(function() { document.getElementById("otherFaxInput").value = document.getElementById("fax_no").value; }, 1000);
                }
            }
        }
    </script>

	<script type="text/plain" id="xbox_script" class="toSource">

        /** initializes x-box input functionality.
         *  should be called once on eform load */
        function initXBoxes() {
			var $selector = $(".input_elements");
            $selector.find(".xBox").click(function() {
                $(this).val($(this).val() === 'X' ? '' : 'X');
				$(this).css("background", "white");
            }).keypress(function(event) {
                // any key press except tab will constitute a value change to the checkbox
                if (event.which != 0) {
                    $(this).click();
                    return false;
                }
            });
        }
    </script>

	<script type="text/plain" id="gender_script" class="toSource">

        /** pre-check checkboxes and xboxes based on patient gender */
        function initPrecheckedCheckboxes() {
            var $selector = $(".input_elements");
            var $patientGender = $("#PatientGender");
            if ($patientGender) {
                var filter = ".gender_precheck_" + $patientGender.val();
                $selector.find("input[type=checkbox]").filter(filter).prop('checked', true);
                $selector.find(".xBox").filter(filter).val('X');
				$selector.find(".cradio").filter(filter).val('X');
            }
        }
    </script>

	<script type="text/plain" id="radio_script" class="toSource">

        /** This function ensures only one box in the radio group will be checked */
        function myupdate(vid) {
            var x = document.getElementsByClassName(vid.getAttribute("class"));
            var mygroup = $(x).attr("class").split(" ");
            for (i = 0; i < mygroup.length; i++) {
                if (mygroup[i].indexOf("only-one-radio") > -1) {
                    var getmyclass = mygroup[i]
                }
            }
            var x = document.getElementsByClassName(getmyclass);
            if (getmyclass.indexOf("only-one-radio#") < 0) { //if there is only one member of the radiogroup...
                alert("This will act like a checkbox");
                if (vid.value == "X") {
                    vid.value = "";
                    return
                } else {
                    vid.value = "X"
                    return
                }
            } else {
                for (var i = 0; i < x.length; i++) {
                    x[i].style.boxShadow = "inset 0 0 0 1000px white"
                    x[i].value = "";
                    vid.value = "X"
                    //vid.style.boxShadow = "inset 0 0 0 1000px black"  //comment this line to inactivate black box*************************************
                }
            }
        }
    </script>

	<script type="text/plain" id="date_script" class="toSource">

        /** Match apconfig.xml so tabbing out of a prefilled DOB preserves its day and month. */
        function initCalendar() {
            var dobFormats = { dobc: "%d/%m/%Y", dobc2: "%Y/%m/%d", dobc3: "%m/%d/%Y" };
            var dlist = document.getElementsByClassName("hasDatepicker");
            for (var i = 0; i < dlist.length; i++) {
                var field = dlist[i];
                var format = dobFormats[field.getAttribute("oscarDB")] || "%Y-%m-%d";
                Calendar.setup({ inputField: field.id, ifFormat: format, button: field.id });
                field.value = field.value.substring(0, 10);
            }
			//update all date classes
            var x = document.getElementsByClassName('mydateclass');
            for (i = 0; i < x.length; i++) {
                x[i].focus()
            }
        }
    </script>

	<script type="text/plain" id="standAlone_script" class="toSource">

        /** This function is called on load to change paths to local */
        function reImg() {
            // for stand alone development without uploading to OSCAR
            var strLoc = window.location.href.toLowerCase();
            if (strLoc.indexOf("https") == -1) {
                if (document.getElementById("gen_backgroundImage1")) {
                    var src1 = document.getElementById("gen_backgroundImage1").src;
                    document.getElementById("gen_backgroundImage1").src = src1.replace(/\$%7Boscar_image_path%7D/g, "");
                }
				if (document.getElementById("BGImage1")) {
                    var src1 = document.getElementById("BGImage1").src;
                    document.getElementById("BGImage1").src = src1.replace(/\$%7Boscar_image_path%7D/g, "");
                }
				if (document.getElementById("signature")) {
                    var src1 = document.getElementById("signature").src;
                    document.getElementById("signature").src = src1.replace(/\$%7Boscar_image_path%7D/g, "");
                }
				var els = document.getElementsByClassName( "stamp" );
				if (els.length > 0) {
					Array.prototype.forEach.call(els, function(el) {
						el.src = el.src.replace(/\$%7Boscar_image_path%7D/g, "");
					});
				}
                if (document.getElementById("mySidenavGen2")) {
                    var src2 = document.getElementById("mySidenavGen2").src;
                    document.getElementById("mySidenavGen2").src = src2.replace(/\$%7Boscar_image_path%7D/g, "");
                }
            }
        }

        /** This function called on init to disable form buttons */
        function disableButtons() {

            //Check if this is standalone
            var x = window.location.toString()
            if (x.indexOf("eform") > -1) {
                $('#SubmitButton').prop('disabled', false);
                $('#PrintSubmitButton').prop('disabled', false);

                if ($('#SaveAsButton')) {
                    $('#SaveAsButton').prop('hidden', false);
                }
            } else {
                $('#SubmitButton').prop('disabled', true);
                $('#PrintSubmitButton').prop('disabled', true);
                if ($('#SaveAsButton')) {
                    $('#SaveAsButton').prop('hidden', true);
                }
            }

        }
    </script>


	<script type="text/plain" id="allno_script" class="toSource">

        /** This function is called on load to initialse all no button */
        function initAllNo() {
            var z = document.getElementsByClassName("all-no-button2");
            for (var i = 0; i < z.length; i++) {
                z[i].addEventListener("click", function() {
                    allno();
                });
            }
        }

        /** This function this checks All No on click */
        function allno() {
            var x = document.getElementsByClassName("all-no");
            for (var i = 0; i < x.length; i++) {
                x[i].value = "X";
				//x[i].style.boxShadow = "inset 0 0 0 1000px black"  //comment this line to inactivate black box
            }
            var x = document.getElementsByClassName("clear-yes");
            for (var i = 0; i < x.length; i++) {
                x[i].value = "";
                x[i].style.boxShadow = "inset 0 0 0 1000px white";
            }
        }

	</script>


	<script type="text/plain" id="eform_script" class="toSource">

    <!-- a collection of standard scripts for the base eform -->

        var needToConfirm = false;
        document.onkeyup=setDirtyFlag();

        /** call this to prevent closing the window without a confirmation */
        function setDirtyFlag() {
            needToConfirm = true;
        }
        /** call this to prevent the exit confirmation popup when closing the window */
        function releaseDirtyFlag() {
            needToConfirm = false;
        }

        window.onbeforeunload = confirmExit;
        /** This function will prevent the window from closing
         * without confirmation when unsaved changes have been made */
        function confirmExit(){
            if (needToConfirm){
                return "You have attempted to leave this page. If you have made any changes to the fields without clicking the Save button, your changes will be lost. Are you sure you want to exit this page?";
            }
        }

        /** This function is called onload to activate onblur events if needed */
        function focusAll() {
            $('.gen_input').each(function() {
                var x = $(this).attr("onblur")
                if (x) {
                    if (x.indexOf("fixSin(this)") > -1) {
                        $(this).blur()
                    }
                    if (x.indexOf("dateReformat(this") > -1) {
                        $(this).blur()
                    }
                }
            });
        }

        /** This function is called when the print button is clicked */
        function onEformPrint() {
            window.print();
        }

        /** This function is called when the eform submit button is clicked */
        function onEformSubmit() {
            releaseDirtyFlag();
            document.forms[0].submit();
        }

        /** This function is called when the eform print & submit button is clicked */
        function onEformPrintSubmit() {
            onEformPrint();
            releaseDirtyFlag();
            setTimeout(function() { document.forms[0].submit(); }, 2000);
        }

    <!-- eForm specific scripts below -->
</script>

</head>
<body>
    <%-- Keep the AJAX token outside the template, including PDF exports. --%>
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <!--Float bar Main Gen-->
    <div id="mySidenavGen" class="sidenav DoNotPrint">
    </div>
    <!--End Float bar Main Gen-->
    <div id="main_container" data-start="eform.visualEditor" data-settings="${carlos:forJsonAttribute(page.settings)}">
        <div id="eform_view_wrapper">
            <div id="eform_container" class="toSource">
                <form id="inputForm" method="get" action="get">
                    <div id="BottomButtons" class="DoNotPrint">
                        <!-- Form Control Buttons -->
						<label for="subject"><fmt:message key="eform.visual.editor.label.subject"/></label>
                        <input id="subject" name="subject" style="width: 220px;" type="text">
                        <input id="SubmitButton" name="SubmitButton" data-on-click="visualEditor.submit" type="button" value="<fmt:message key="eform.visual.editor.button.submit"/>">
                        <input id="PrintButton" name="PrintButton" data-on-click="visualEditor.print" type="button" value="<fmt:message key="eform.visual.editor.button.print"/>">
                        <input id="PrintSubmitButton" name="PrintSubmitButton" data-on-click="visualEditor.printSubmit" type="button" value="<fmt:message key="eform.visual.editor.button.printAndSubmit"/>">
                    </div>
                </form>
            </div>
        </div>
        <div id="control">
            <%-- Which stored form the canvas is attached to, once one is loaded or saved (#3166). --%>
            <div id="gen-editingBanner" class="gen-editingBanner DoNotPrint" role="status" hidden>
                <span><fmt:message key="eform.visual.editor.banner.editing"/> #<span id="gen-editingFid"></span></span>
                <a id="gen-editHtmlSourceLink" href="#"><fmt:message key="eform.uploadhtml.editHtmlSource"/></a>
                <p id="gen-convertedNotice" hidden><fmt:message key="eform.visual.editor.banner.converted"/></p>
            </div>
            <div id="control_menu_1">
                <h3><fmt:message key="eform.visual.editor.heading.loadExistingEForm"/></h3>
                <div id="control_menu_1-load" class="flexV">
                </div>
                <h3><fmt:message key="eform.visual.editor.heading.pageSetup"/></h3>
                <div id="control_menu_1-page_setup" class="flexV">
                    <c:if test="${page.pdfImportEnabled}">
                    <div id="pdfTools" class="carlos-eform-ui" data-page-date="${carlos:forHtmlAttribute(page.pdfPageDate)}" hidden>
                        <select id="pdfMode" aria-label="<fmt:message key="eform.visual.pdf.import"/>">
                            <option value="auto"><fmt:message key="eform.visual.pdf.automatic"/></option>
                            <option value="visual"><fmt:message key="eform.visual.pdf.visual"/></option>
                            <option value="background"><fmt:message key="eform.visual.pdf.background"/></option>
                        </select>
                        <label for="pdfFile" hidden><fmt:message key="eform.visual.pdf.import"/></label>
                        <input type="file" id="pdfFile" accept="application/pdf,.pdf" hidden>
                        <button type="button" id="pdfImport"><fmt:message key="eform.visual.pdf.import"/></button>
                        <select id="pdfScope" aria-label="<fmt:message key="eform.visual.pdf.all"/>"><option value=""><fmt:message key="eform.visual.pdf.all"/></option></select>
                        <button type="button" id="pdfDetect"><fmt:message key="eform.visual.pdf.detect"/></button>
                        <button type="button" id="pdfTag"><fmt:message key="eform.visual.pdf.tag"/></button>
                        <button type="button" id="pdfUndo" disabled><fmt:message key="eform.visual.pdf.undo"/></button>
                        <p><fmt:message key="eform.visual.pdf.notice"/></p>
                    </div>
                    </c:if>
                </div>
                <h3><fmt:message key="eform.visual.editor.heading.formBuilding"/></h3>
                <div id="control_menu_1-placement" class="flexV gen-allow_drag">
                </div>
                <h3><fmt:message key="eform.visual.editor.heading.formStylization"/></h3>
                <div id="control_menu_1-stylize">
                </div>
                <h3><fmt:message key="eform.visual.editor.heading.finalize"/></h3>
                <div id="control_menu_1-finalize">
                </div>
            </div>
        </div>
    </div>
<c:if test="${page.pdfImportEnabled}">
<dialog id="pdfReview" class="carlos-eform-ui" aria-labelledby="pdfHeading">
    <header><strong id="pdfHeading"><fmt:message key="eform.visual.pdf.review"/></strong> <output id="pdfStatus"></output></header>
    <p><fmt:message key="eform.visual.pdf.notice"/> <b id="pdfAppend"><fmt:message key="eform.visual.pdf.append"/></b></p>
    <div id="pdfResults"></div>
    <footer>
        <button type="button" id="pdfCancel"><fmt:message key="eform.visual.pdf.cancel"/></button>
        <button type="button" id="pdfApply" disabled><fmt:message key="eform.visual.pdf.apply"/></button>
    </footer>
    <div hidden id="pdfMessages">
        <span data-key="error"><fmt:message key="eform.visual.pdf.error"/></span>
        <span data-key="unsupported"><fmt:message key="eform.visual.pdf.unsupported"/></span>
        <span data-key="limit"><fmt:message key="eform.visual.pdf.limit"/></span>
        <span data-key="empty"><fmt:message key="eform.visual.pdf.empty"/></span>
        <span data-key="unread"><fmt:message key="eform.visual.pdf.unread"/></span>
        <span data-key="untagged"><fmt:message key="eform.visual.pdf.untagged"/></span>
        <span data-key="signature"><fmt:message key="eform.visual.pdf.signature"/></span>
        <span data-key="missing"><fmt:message key="eform.visual.pdf.missing"/></span>
        <span data-key="reading"><fmt:message key="eform.visual.pdf.reading"/></span>
        <span data-key="name"><fmt:message key="eform.visual.pdf.name"/></span>
    </div>
</dialog>
</c:if>
<div id="dialog-form" title="<fmt:message key="eform.visual.editor.dialog.attachNewFunction"/>">
  <p class="validateTips"><fmt:message key="eform.visual.editor.dialog.functionParticularsPrefix"/><span id="typeFlag"></span><fmt:message key="eform.visual.editor.dialog.functionParticularsSuffix"/></p>
  <form>
    <fieldseter>
      <label for="event_name"><fmt:message key="eform.visual.editor.label.triggeringEventName"/></label>
      <select name="event_name" id="event_name" style="width:100%; padding: 0.4em; height:2em; background-color: white;">
	  <option val="onclick">onclick</option>
	  <option val="onblur">onblur</option>
	  <option val="onmousedown">onmousedown</option>
	  <option val="onmouseup">onmouseup</option>
	  <option val="onchange">onchange</option>
	  <option val="oninput">oninput</option>
	  <option val="onfocus">onfocus</option>
	  </select><br><br>
      <label for="parameters"><fmt:message key="eform.visual.editor.label.functionParameters"/></label>
      <input type="text" name="parameters" id="parameters" value="this" style="width:100%; padding: 0.4em; height:1em;">
        <br><br>
        <pre id="daFcn"></pre>
      <!-- Allow form submission with keyboard without duplicating the dialog button -->
      <input type="submit" tabindex="-1" style="position:absolute; top:-1000px">
    </fieldset>
  </form>
</div>

</body>

</html>
