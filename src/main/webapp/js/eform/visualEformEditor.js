/*
 * Copyright (c) 2012-2018. CloudPractice Inc. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    var runStandaloneVersion = false;
    var EDITOR_SETTINGS = {};
    var EFORM_I18N = {};
    var onEformSubmit = function () { return false; };
    var onEformPrint = function () { return false; };
    var onEformPrintSubmit = function () { return false; };

    function readSourceTemplate(id) {
        var el = document.getElementById(id);
        return el ? el.textContent.replace(/<\\\/script>/gi, '<' + '/script>') : '';
    }

    /**
     * Attaches an event handler attribute serialized into exported eForm HTML
     * (which runs under EFormContentSecurityPolicy.RENDERED_FORM). The editor
     * itself executes under strict scriptPolicy (script-src-attr 'none').
     */
    function setExportedFormHandler(element, eventName, handlerCode) {
        if (!element || !eventName) {
            return;
        }
        if (handlerCode === null || handlerCode === undefined || handlerCode === '') {
            element.removeAttribute(eventName);
        } else {
            element.setAttribute(eventName, handlerCode);
        }
    }

    function populateAttachableFunctions() {
        var registry = [
            SELECT_FUNCTION,
            copyToEncounter,
            maketime,
            myerror,
            makehyperlink,
            removeLineFeeds,
            dateReformat,
            openNav,
            closeNav,
            updateReq,
            fixSin,
            SaveHTML,
            LinkXBoxfunction,
            LinkTextBoxfunction,
            stretchy,
            copyField,
            copyToSubject,
            textToSubject
        ];
        functionTitles = [];
        functionCode = [];
        for (var i = 0; i < registry.length; i++) {
            functionTitles[i] = registry[i].name;
            functionCode[i] = registry[i];
        }
    }

       //for a unique identifier
	   //myunique = prompt("Enter Unique Identifier","")  //2021-Jan-10 commented out May-01-2024

        // Guard to prevent ReferenceError in standalone mode: jQuery is loaded
        // asynchronously via jq.onload, so $ may not be defined when this script
        // block runs. The buttons have no disabled attribute by default, making
        // this a no-op in practice, but without the guard the ReferenceError
        // would also stop window.moveTo() and the resize code below from running.
        function enableEditorButtons() {
            if (window.jQuery) {
                $('#SubmitButton').attr('disabled', false);
                $('#PrintSubmitButton').attr('disabled', false);
                $('#subject').attr('disabled', false);
            }
        }

        function custom_alert( message, title ) {
            if ( !title )
                title = EFORM_I18N.alertTitle;

            if ( !message )
                message = EFORM_I18N.noMessage;

            var buttons = {};
            buttons[EFORM_I18N.buttonOk] = function() {
                $( this ).dialog( 'close' );
            };
            $('<div></div>').text( message ).dialog({
                title: title,
                resizable: true,
                modal: true,
                buttons: buttons
            });
        }


        function expandEditorWindow() {
            window.moveTo(0, 0);
            if (document.all) {
                top.window.resizeTo(screen.availWidth, screen.availHeight);
            } else if (document.layers || document.getElementById) {
                if (top.window.outerHeight < screen.availHeight || top.window.outerWidth < screen.availWidth) {
                    top.window.outerHeight = screen.availHeight;
                    top.window.outerWidth = screen.availWidth;
                }
            }
        }

        function dbWindow(qq) {
            if (runStandaloneVersion) {
                var myDbWindow = window.open('Eform_dbtags', 'mywindow', 'width=800, height=800,  top=0, left=0')
                myDbWindow.moveTo(0, 0);
            } else {
                var myDbWindow = window.open(EDITOR_SETTINGS.dbTagsUrl || 'Eform_dbtags', 'mywindow', 'width=800, height=800,  top=0, left=0')
                myDbWindow.moveTo(0, 0);
            }
            // Get the modal
            var modal = myDbWindow;
            // When the user clicks anywhere outside of the modal, close it
            window.onclick = function(event) {
                if (event.target != modal) {
                    modal.close()
                }
            }
        }

        function openNavGen() {
            //window.resizeTo(1100,900)
            document.getElementById("mySidenavGen").style.width = "250px";
        }

        function closeNavGen() {
            document.getElementById('mySidenavGen').style.width = '0';
            //document.getElementById('mySidenavGen').style.visibility = "hidden";
        }

        function mydraginput(myelement) {
            $(myelement).parent().attr('title', 'Click to drag. DoubleClick to activate'); //2020-May-12

            var e = document.getElementById('MeasureSelect');
            if (e) {
                if ($('#toggleGOscarDbCheckbox5').prop('checked') && $('#toggleGOscarDbCheckbox10').prop('checked') && $('#toggleGOscarDbCheckbox7').prop('checked')) {
                    myelement.name = 'm$' + $(e).val() + '#value';
                }
                if ($('#toggleGOscarDbCheckbox5').prop('checked') && $('#toggleGOscarDbCheckbox10').prop('checked') && $('#toggleGOscarDbCheckbox8').prop('checked')) {
                    myelement.name = 'm$' + $(e).val() + '#dateObserved'
                }
            }
        }

        function measureTagfx(myelement) { //function for measurement tags
            var myinput = $('#textBoxTemplate').find('input')
            if ($('#toggleGOscarDbCheckbox5').prop('checked')) { //2020-May-02
                $('#someName').val(""); // 2020-May-03

                var e = document.getElementById('MeasureSelect');
                if ($('#toggleGOscarDbCheckbox7').prop('checked')) {
                    $('#textBoxTemplate').find(':input').attr('oscarDB', 'm$' + $(e).val() + '#value');
                    $('#textBoxTemplate').find(':input').attr('title', 'm$' + $(e).val() + '#value'); //2019-Feb-15
                    //$textAreaTemplate.find('textarea').removeAttr('title'); //2019-Feb-15
                }
                if ($('#toggleGOscarDbCheckbox8').prop('checked')) {
                    $('#textBoxTemplate').find(':input').attr('oscarDB', 'm$' + $(e).val() + '#dateObserved');
                    $('#textBoxTemplate').find(':input').attr('title', 'm$' + $(e).val() + '#dateObserved'); //2019-Feb-15
                }
            }
        }

        var measureArray = [];

        function getMeasures(measure) {
            //scrape to get the measurements on this system
            //converted to asynchronous to significantly speed ui load
            var newURL = EDITOR_SETTINGS.measurementsUrl || '../encounter/oscarMeasurements/SetupDisplayMeasurementTypes';
            $.ajax({
                type: "GET",
                url: newURL,
                async: true,
                success: function(data) {
                    var str = data //local variable
                    if (!str) {
                        return;
                    }
                    var myRe = /mType=([a-zA-Z0-9]+)/g
                    var myArray;
                    var i = 0;
                    while ((myArray = myRe.exec(str)) !== null) {
                        measureArray[i] = myArray[1];
                        i = i + 1;
                    }
                },
                error: function(jqXHR, textStatus, errorThrown) {
                    console.error("Failed to load measurements:", textStatus, errorThrown);
                }
            });

        }


        //Detect browser
        navigator.sayswho = (function() {
            var ua = navigator.userAgent,
                tem,
                M = ua.match(/(opera|chrome|safari|firefox|msie|trident(?=\/))\/?\s*(\d+)/i) || [];
            if (/trident/i.test(M[1])) {
                tem = /\brv[ :]+(\d+)/g.exec(ua) || [];
                return 'IE ' + (tem[1] || '');
            }
            if (M[1] === 'Chrome') {
                tem = ua.match(/\b(OPR|Edge)\/(\d+)/);
                if (tem != null) return tem.slice(1).join(' ').replace(/OPR/g, 'Opera');
            }
            M = M[2] ? [M[1], M[2]] : [navigator.appName, navigator.appVersion, '-?'];
            if ((tem = ua.match(/version\/(\d+)/i)) != null) M.splice(1, 1, tem[1]);
            return M.join(' ');
        })();
        var browser_version = navigator.sayswho
        console.log(browser_version);
        // declare variables for listfc to be reused when creating source
        var functionTitles = [];
        var functionCode =[];

        function listfc() { //create a select list of functions
            // var myDiv = document.getElementById('ui-id-1'); //Append option list to page //??????????
            openNavGen();
            var myDiv = document.getElementById('mySidenavGen');
            myDiv.style.padding = "50px 10px 20px 30px";
            $('#mySidenavGen').css('background-color', 'grey')

            //Create array of options to be added
            var array = [];
            var arraycontent = [];

            populateAttachableFunctions();
            //Create and append select list
            var selectList = document.createElement('select');
            selectList.id = 'mySelect';
            myDiv.append(selectList);
            for (var i = 0; i < functionTitles.length; i++) {
                var option = document.createElement('option');
                option.value = functionCode[i];
                option.title = functionCode[i];
                option.text = functionTitles[i];
                selectList.appendChild(option);
            }

        }

        var input5 = document.createElement('input');
        input5.type = 'button';
        input5.id = "inputE"
        input5.value = 'Reset Yellow Radios';
        input5.onclick = showAlert5;
        input5.setAttribute('style', 'font-size:14px;position:fixed;top:30px;left:550px;');

        function showAlert5() {
            for (var q = 0; q < Rad.length; q++) {
                qq = document.getElementById(RadMain[q])
                qq.style.backgroundColor = "aquamarine";
                $(qq).removeClass("all-no")
                $(qq).removeClass("clear-yes")
            }
            $('#inputE').hide();
            $('#inputD').hide();
            Rad = []
            RadMain = []
        }

        var input4 = document.createElement('input');
        input4.type = 'button';
        input4.id = "inputD"
        input4.value = 'Group the No radio buttons';
        input4.onclick = showAlert4;
        input4.setAttribute('style', 'font-size:14px;position:fixed;top:30px;left:300px;');

        function showAlert4() {
            for (q = 0; q < Rad.length; q++) {
                qq = document.getElementById(RadMain[q])
                var mygroup = $(qq).attr("class").split(" ");
                for (i = 0; i < mygroup.length; i++) {
                    if (mygroup[i].indexOf("only-one-radio") > -1) {
                        var getmyclass = mygroup[i]
                    }
                }
                zz = document.getElementsByClassName(getmyclass)
                for (i = 0; i < zz.length; i++) {
                    tt = document.getElementById(zz[i].id)
                    $(tt).addClass("clear-yes")
                }
                qq.style.backgroundColor = "aquamarine";
                $(qq).addClass("all-no")
                $(qq).removeClass("clear-yes")
            }
            $('#inputD').hide();
            $('#inputE').hide();
        }

        var input = document.createElement('input');
        input.type = 'button';
        input.id = "inputA"
        input.value = 'Group Yellow Radios';
        input.onclick = showAlert;
        input.setAttribute('style', 'font-size:14px;position:fixed;top:30px;left:300px;');

        function showAlert() {
            groupTitle = "";
			var k;
            for (q = 0; q < Rad.length; q++) { // Rad is an array of ids
                qq = document.getElementById(Rad[q]);
				// only update Radios that are backgroundColor of yellow
				if ( qq.style.backgroundColor == "yellow" ) {
					if (typeof k === 'undefined') {
						k = q;
					};
					console.log("updating id "+ Rad[q] + " with class only-one-radio#"+ Rad[k]);
					qq.style.backgroundColor = "aquamarine";
					$(qq).removeClass("only-one-radio").addClass("only-one-radio" + "#" + Rad[k]);
					if (!groupTitle) {
						groupTitle = prompt("Enter a descriptive Title for the Group", Rad[k]);
					}
					document.getElementById(RadMain[q]).title = groupTitle;
				}
            }
            $('#inputA').hide();
            $('#inputC').show();
        }

        var input1 = document.createElement('input');
        input1.type = 'button';
        input1.id = "inputB"
        input1.value = 'Reset Yellow Radios';
        input1.onclick = showAlert1;
        input1.setAttribute('style', 'font-size:14px;position:fixed;top:30px;left:500px;');

        function showAlert1() {
            for (q = 0; q < Rad.length; q++) { // Rad is an array of ids
                qq = document.getElementById(Rad[q])
                qq.style.backgroundColor = "pink";
                qq.name = qq.id
                myreset = $(qq).attr("class").split(" ");
                for (i = 0; i < myreset.length; i++) {
                    if (myreset[i].indexOf("only-one-radio") > -1) {
                        $(qq).removeClass(myreset[i]);
                    }
                }
                document.getElementById(RadMain[q]).title = "nill"
            }
            $('#inputB').hide();
        }
        var input3 = document.createElement('input');
        input3.type = 'button';
        input3.id = "inputC"
        input3.value = 'Group completed. Start new group';
        input3.onclick = showAlert3;
        input3.setAttribute('style', 'font-size:14px;position:fixed;top:30px;left:200px;');

        function showAlert3() {
            Rad = []
            RadMain = []
            $('#inputC').hide();
            $('#inputB').hide();
        }

        function myextrastep(vthis) {
            x = vthis
            y = vthis.firstElementChild
            x.title = "Click here to set all no"
            if (y.id.indexOf("gen_input") > -1) {
                y.id = "Gen_ButtonId"
                y.name = "Gen_ButtonId"
            }
            if (x.id.indexOf("gen_widgetId") > -1) {
                x.id = "Gen_Widget_ButtonId"
            }

            if (confirm("Have you completed grouping the radioboxes?")) {
                AllNoSetflag = "on"
                SetAllNo(vthis)
            } else {
                AllNoSetflag = "off"
            }
        }

        function SetAllNo(vthis) { //starts the process of all-no
            document.getElementById('control_menu_1-placement-tabs-0').append(input4);
            document.getElementById('control_menu_1-placement-tabs-0').append(input5);
            $('#inputD').show();
            $('#inputE').show();
            document.getElementById('inputD').style.backgroundColor = "yellow";
            document.getElementById('inputE').style.backgroundColor = "red";
            y = vthis.firstElementChild.id
            if (y.indexOf("gen_input") > -1) {
                x = document.getElementById(vthis.id).id
                document.getElementById(y).style.backgroundColor = "yellow";

                if (!Rad.includes(x)) { //setup array of dblclicked elements no duplicates
                    Rad[Rad.length] = x
                    RadMain[Rad.length - 1] = y
                }
            }
        }

        // The widget handlers below read the widget's input as vthis.firstElementChild, not
        // childNodes[0]: a form re-opened from its saved source has a whitespace text node first
        // (the generator puts a newline between every tag), and reading .id or .className off that
        // threw on every double-click once the library opened saved forms here (#3166).
        function mydclick2(vthis) {
            Rad = []
            if ($('#ui-id-11').css('color') == "rgb(255, 255, 255)") { // on finalization tab
                //alert("not on this page")
                return
            }
            if ($('#ui-id-10').css('color') == "rgb(255, 255, 255)") { // on finalization tab
                //alert("not on this page")
                return
            }

            if ($('#ui-id-1').css('color') == "rgb(255, 255, 255)") { //check which tab is open
                document.getElementById('control_menu_1-placement-tabs-0').append(input);
                document.getElementById('control_menu_1-placement-tabs-0').append(input1);
                document.getElementById('control_menu_1-placement-tabs-0').append(input3);
            }

            if ($('#ui-id-2').css('color') == "rgb(255, 255, 255)") {
                document.getElementById('control_menu_1-placement-tabs-1').append(input);
                document.getElementById('control_menu_1-placement-tabs-1').append(input1);
                document.getElementById('control_menu_1-placement-tabs-1').append(input3);
            }

            var y = (vthis.firstElementChild)

            if (y.className.indexOf("only-one-radio") > -1) { // 2020-May-25
                RadMain[RadMain.length] = y
                $(y).css("background-color", "orange"); // !important
                linkTo = "LinkedTo-" + y.id + "-" + y.title
            }

            if (y.className.indexOf("xBox") > -1) {
                if (RadMain.length > 0) {
                    alert("Only one master box can be selected. Click reset to restart if needed")
                    return
                }
                $(y).css("background-color", "orange"); // !important
                RadMain[RadMain.length] = y
            }

            if (y.className.indexOf("TextBox") > -1) {
                if (!Rad.includes(y)) {
                    $(y).css("border", "3px solid orange");
                    Rad[Rad.length] = y
                }

            }

            if (y.className.indexOf("TextArea") > -1) {
                if (!Rad.includes(y)) {
                    $(y).css("border", "3px solid orange");
                    Rad[Rad.length] = y
                }

            }

            $('#inputA').show();
            $('#inputA').val("Link Orange Boxes")
            $('#inputA').prop("onclick", null).off("click");; //remove previous onclick event

            $('#inputA').click(function() { //add new function

                if (RadMain.length < 1) {
                    alert("Select one Master checkbox")
                    return
                }

                for (i = 0; i < Rad.length; i++) {
                    Rad[i].title = "LinkedTo-" + RadMain[0].id + "-" + RadMain[0].title
                }

                $('#inputA').hide();
                $('#inputC').show();
                //reset
                RadMain[0].style.backgroundColor = "aquamarine";
                RadMain = []

                for (i = 0; i < Rad.length; i++) {
                    Rad[i].style.backgroundColor = "";
                    Rad[i].style.border = ""
                }
                Rad = []
                //end reset
            });

            $('#inputB').show();
            $('#inputB').val("Reset Orange Boxes")
            $('#inputB').prop("onclick", null).off("click"); //remove previous onclick event
            $('#inputB').click(function() {
                //Reset RadMain
                if (RadMain.length > 0) {
                    RadMain[0].style.backgroundColor = "aquamarine";
                    RadMain = []
                }

                //Reset Rad
                for (i = 0; i < Rad.length; i++) {
                    var y = Rad[i]
                    y.style.backgroundColor = "";
                    y.style.border = ""
                }
                Rad = []

            });

            $('#inputC').hide();
            document.getElementById('inputA').style.backgroundColor = "orange";
            document.getElementById('inputB').style.backgroundColor = "red";
            document.getElementById('inputC').style.backgroundColor = "lightgreen";
        }

        function mydclick(vthis) {
            if (AllNoSetflag == "off") {
                if ($('#ui-id-11').css('color') == "rgb(255, 255, 255)") { // on finalization tab
                    //alert("not on this page")
                    return
                }
                if ($('#ui-id-10').css('color') == "rgb(255, 255, 255)") { // on finalization tab
                    //alert("not on this page")
                    return
                }

                if ($('#ui-id-1').css('color') == "rgb(255, 255, 255)") { //check which tab is open
                    document.getElementById('control_menu_1-placement-tabs-0').append(input);
                    document.getElementById('control_menu_1-placement-tabs-0').append(input1);
                    document.getElementById('control_menu_1-placement-tabs-0').append(input3);
                }

                if ($('#ui-id-2').css('color') == "rgb(255, 255, 255)") {
                    document.getElementById('control_menu_1-placement-tabs-1').append(input);
                    document.getElementById('control_menu_1-placement-tabs-1').append(input1);
                    document.getElementById('control_menu_1-placement-tabs-1').append(input3);
                }

                $('#inputA').val("Group Yellow Radios")
                $('#inputB').val("Reset Yellow Radios")
                document.getElementById("inputA").onclick = function() {
                    showAlert();
                }; //2020-May-27

                $('#inputA').show();
                $('#inputB').show();
                $('#inputC').hide();
                document.getElementById('inputA').style.backgroundColor = "yellow";
                document.getElementById('inputB').style.backgroundColor = "red";
                document.getElementById('inputC').style.backgroundColor = "lightgreen";

                //*************combination radio box and linkbox*********  2020-May-25
                var z = (vthis.firstElementChild)
                //alert(Rad)
                if (z.getAttribute('onclick') == 'myupdate(this);LinkXBoxfunction(this)' && Rad.length == 0) {
                    //alert("combination box")
                    var linkTo = "LinkedTo-" + z.id + "-" + z.title
                    //alert(linkTo)
                    $(z).css("background-color", "orange"); // !important
                    $('#inputA').hide();
                    $('#inputB').hide();
                    $('#inputC').hide();

                    mydclick2(vthis)
                    return
                }
                //********************
                y = vthis.firstElementChild.id
                vthis.title = y
                x = document.getElementById(y)
                if (!Rad.includes(x.id)) { //setup array of dblclicked elements no duplicates
                    Rad[Rad.length] = x.id
                    RadMain[Rad.length - 1] = vthis.id
                }
                x.style.backgroundColor = "yellow";
            } else {
                SetAllNo(vthis)
            }
        }

        /** GLOBAL SCOPE CONSTANTS */
        var CONFIRM_PAGE_REMOVE_TITLE = "Confirm Page Removal";
        var CONFIRM_PAGE_REMOVE_MESSAGE = "You are about the remove a page from the eform. " +
            "This will delete any work on the page and cannot be undone. Are you sure you want to delete the page?";

        var OSCAR_SAVE_MESSAGE_NEW = "Save As New Eform";
        var OSCAR_SAVE_MESSAGE_UPDATE = "Update Eform";

        // make sure .page_container css matches this when modifying
        var eFormPageWidthPortrait = 800; //850 //800
        var eFormPageHeightPortrait = 1000; //1100
        var eFormPageWidthLandscape = 1100;
        var eFormPageHeightLandscape = 800;

        var defaultTextBoxWidth = 130; //256
        var defaultTextBoxHeight = 16; //16
        var defaultCheckboxSize = 14; //12
        var defaultbboxSize = 64;
        var defaultShapeSize = 64;

        var checkboxSizeRange = [1, 128];
        var textBoxSizeRange = [1, 1024];

        var inFirefox = (navigator.userAgent.search("Firefox") >= 0);
        var inChrome = (navigator.userAgent.search("Chrome") >= 0);
        var eFormViewMinWidth = 375; //px
        var eFormViewPadding = 25; //px
        // Fallback delay (ms) for revoking Blob URLs opened in a new window
        var BLOB_URL_REVOKE_TIMEOUT_MS = 60000;

        var defaultIncludeFaxControl = true;
        var defaultEnableSnapGuides = true;
        var defaultShowRuler = false;
        var defaultMenuOpenIndex = 1; // control menu accordion tab index

        /* define the base names for generated elements. */
        var baseWidgetName = "gen_widgetId";
        var baseButtonName = "gen_buttonId";
        var baseInputName = "gen_inputId";
        var baseBackImageName = "gen_backgroundImage";
        var baseImageWidgetName = "gen_dragImageTemplate";
        var baseSignatureDataName = "gen_signatureData";
        var basePageName = "page_";

        var XBOX_INPUT_SELECTOR = ".xBox";
        var TEXT_INPUT_SELECTOR = ":input[type=text]:not(.xBox), textarea";
        var CHEK_INPUT_SELECTOR = ":input[type=checkbox]";
        var GENDER_PRECHECK_CLASS_SELECTOR = "[class*=gender_precheck_]";

        var OSCAR_DISPLAY_IMG_SRC = "../eform/displayImage?imagefile=";
        var OSCAR_PROVIDER_SIGNATURE_IMG_SRC = "../provider/providerSignatureImage";
        var OSCAR_EFORM_ENTITY_URL = "../ws/rs/eform/";
        var OSCAR_EFORM_SEARCH_URL = "../ws/rs/eforms/";
        var OSCAR_EFORM_HTML_EDITOR_URL = "../eform/efmformmanageredit?fid=";

        /** GLOBAL SCOPE VARIABLES */
        var groupTitle
        var linkTo
        var setSideBar
        var eformName = "Untitled eForm";
		var defaultFaxNo = "";
        var textBordersVisibleState = 1;
        var xboxBordersVisibleState = 0;
        var orientationIndex = 0; //portrait 0 vs landscape 1 vs custom 2

        var Rad = []
        var RadMain = []
        var AllNoSetflag = "off";
        var newTitle = "";
		var myunique = "";

        var checkboxSize = defaultCheckboxSize;
        var textBoxWidth = defaultTextBoxWidth;
        var textBoxHeight = defaultTextBoxHeight;
        var eFormPageWidth = eFormPageWidthPortrait;
        var eFormPageHeight = eFormPageHeightPortrait;
        var enableElementHighlights = false;
        var dragAndDropEnabled = false;

        var etrigger;
        var parameter;

        // stores the current eform id. 0 if new eform.
        var eFormFid = 0;
        var eFormBaseName;
        var eFormBaseFingerprint;

        // The stored template this page was opened for, loaded once init() has built the editor.
        // 0 when the editor was opened to create a new eForm.
        var INITIAL_EFORM_FID = 0;

        // The marker every template saved here carries, so the eForm Library can route its Edit
        // action to this editor only for forms it wrote and nobody has changed since (#3166). Must
        // match EFormEditorResolver.VISUAL_EDITOR_MARKER_NAME / VISUAL_EDITOR_MARKER_CONTENT.
        var VISUAL_EDITOR_MARKER_NAME = "carlos-eform-editor";
        var VISUAL_EDITOR_MARKER_CONTENT = "visual";

        // Sequence number of the latest stored-form load, so a slower, older response cannot
        // replace the canvas (or the attached id) of a load the user started after it.
        var eformLoadSeq = 0;
        // True while a stored form is being fetched: saving then would POST a new copy, because
        // the editor is not attached to the stored form until the load completes.
        var eformLoadPending = false;
        // True while an async save request is in flight: blocks double-submits and concurrent loads/imports.
        var eformSavePending = false;

        // store the list of images on the oscar server so only one load is needed.
        var eFormImageList = [];

        /** oscar db tags hardcoded for standalone. list update date: 2018-10-02 */

        var measureArray = [
        "02", "024UA", "24UR", "5DAA", "A1C", "AACP", "ACOS", "ACR", "ACS", "AEDR", "AELV", "AENC", "AHGM", "AIDU", "ALC", "ALPA", "ALT", "Ang", "ANR", "ANSY",
		"AORA", "ARAD", "ARDT", "ARMA", "ASAU", "ASPR", "AST", "ASTA", "ASWA", "ASYM", "BCTR", "BG", "BMED", "BMI", "BP", "BP", "BP", "CASA", "CD4", "CD4P",
		"CDMP", "CEDE", "CEDM", "CEDS", "CEDW", "CERV", "CGSD", "CIMF", "CMVI", "CODC", "COPE", "COPM", "COPS", "COUM", "CRCL", "CVD", "CXR", "DARB",
		"DEPR", "DESM", "DiaC", "DIER", "DIET", "DIFB", "DIGT", "DM", "DMED", "DMME", "DMSM", "DOLE", "DpSc", "DRCO", "DRPW", "DT1", "DT2", "DTYP",
		"ECG", "EDC", "EDDD", "EDF", "EDGI", "EDND", "EDNL", "EGFR", "EPR", "EXE", "ExeC", "Exer", "EYEE", "FAHS", "FBPC", "FBS", "FEET", "FEET",
		"FEET", "FEET", "FEET", "FEV1", "FGLC", "FICO", "FLUF", "FOBF", "FRAM", "FTE", "FTEx", "FTIn", "FTIs", "FTLS", "FTNe", "FTOt", "FTRe",
		"FTST", "FTUl", "G", "GAD7", "G6PD", "Hb", "HIP", "Hchl", "HDL", "HEAD", "HFCG", "HFCS", "HFMD", "HFMH", "HFMO", "HFMS", "HFMT", "HIVG",
		"HLA", "HpAI", "HpBA", "HPBC", "HPBP", "HpBS", "HpCA", "HPCG", "HPCP", "HR", "HRMS", "HSMC", "HSMG", "HT", "HTN", "HYPE", "HYPM", "IART",
		"iDia", "iEx", "iHyp", "INR", "INSL", "iOth", "iRef", "JVPE", "Kpl", "LcCt", "LDL", "LEFP", "LETH", "LHAD", "LMED", "LMP", "LUCR", "MACA",
		"MACC", "MAMF", "MCCE", "MCCN", "MCCO", "MCCS", "MedA", "MedG", "MedN", "MedR", "MI", "Napl", "NDIP", "NDIS", "NOSK", "NOVS", "NtrC", "NYHA",
		"OSWP", "OSWS", "OTCO", "OthC", "OUTR", "P", "PANE", "PAPF", "PEDE", "PEFR", "PHIN", "PIDU", "PPD", "PRRF", "PSPA", "PSSC", "PsyC", "PVD", "QDSH",
		"RABG", "REBG", "RESP", "RETI", "RPHR", "RPPT", "RVTN", "SCR", "SEXF", "SKST", "SMBG", "SmCC", "SMCD", "SMCP", "SMCS", "SMK", "SmkA", "SmkC",
		"SmkD", "SmkF", "SmkP", "SmkS", "SODI", "SOHF", "SPIR", "SSEX", "STRE", "StSc", "SUAB", "SUO2", "TCHD", "TCHL", "TEMP", "TG", "TOXP", "TRIG",
		"TSH", "TUG", "UAIP", "UALB", "UDUS", "UHTP", "URBH", "USSH", "VB12", "VDRL", "VLOA", "WAIS", "WHR", "WT", "ALB", "ALP", "BILC", "BILT", "BILU",
		"CK", "Clpl", "UA", "ALC", "ALPA", "BP", "DMSM", "POSK", "KEEL", "PSQS", "PTSD", "PHQS", "PHQ9", "DNFS", "NERF", "BPI", "BPII", "BPIS", "IBPL",
		"FAS", "COGA", "HPNP", "SBLT", "SDET", "SUNP", "BTFP", "FLOS", "DILY", "ABO", "AFP", "ALB", "ALP", "ANA", "APOB", "BILI", "BUN", "Clpl", "CK",
		"CRP", "CA", "C125", "C153", "C199", "CEA", "CHLM", "C3", "CMBS", "DIG", "DIL", "ENA", "ESR", "Fer", "FIT", "FOBT", "FT3", "FT4", "GBS", "GC",
		"GGT", "GCT", "GT1", "GT2", "HCO3", "HBEB", "HBEG", "HBVD", "HPYL", "LITH", "MG", "MCV", "PB19", "PHOS", "PLT", "PROT", "PSA", "iPTH", "RF",
		"Rh", "RUB", "TSAT", "URIC", "VZV", "WBC", "OPAE", "OPAB", "OPUS", "DMOE", "02SA", "SKD", "ORSK", "ECHK", "HCON", "BTFT", "HCVA", "HCGA",
		"CIRR", "FIBM", "FIBS", "APRI", "FIB4", "USND", "TXHX", "HCPC", "HAIM", "HBIM", "NEUT", "HIV", "HEPB", "AUDI", "OUDI", "SUDI", "STDI", "TUDI",
		"PSUP", "BARR", "DINC", "UMS", "FEV1BF", "FVCBF", "FEV1PCBF", "FEV1PRE", "FVCPRE", "FEV1PCPRE", "FEV1PCOFPREBF", "FVCRTBF", "FEV1FVCRTBF",
		"PEFRBF", "FEV1AFT", "FVCAFT", "FEV1PCAFT", "FEV1PCOFPREAFT", "FVCRTAFT", "FEV1FVCRTAFT", "PEFRAFT", "ANELV", "CNOLE", "WHE", "HFMR", "ASWAN",
		"HFSFT", "HFSDZ", "HFSSC", "HFSDE", "HFSDR", "HFSON", "HFSDP", "SPIRT", "COPDC", "RABG2", "EPR2", "ACOSY", "ACTSY", "ADYSY", "AWHSY",
		"CTDPW", "DYDPW", "WHDPW", "COPDC", "ACOSY", "ACTSY", "ADYSY", "AWHSY"
        ];

		var oscarDatabaseTags = [
		"time", "today", "appt_date", "current_form_id", "current_form_data_id", "current_user", "current_user_fname", "current_user_lname",
		"current_user_fname_lname", "current_user_ohip_no", "current_user_specialty_code", "current_user_specialty", "current_user_cpsid", "current_user_id",
		"current_user_address", "current_user_work_phone", "current_user_email", "current_user_fax", "current_user_team", "current_user_signature",
		"patient_name", "first_last_name", "patient_nameL", "patient_nameF", "patient_nameM", "patient_alias", "patient_title", "patient_id", "label",
		"residential_address", "address", "addressline", "address_street_number_and_name", "province", "city", "postal", "dob", "dobc", "dobc2", "dobc3",
		"dob_MONTH-dd-yyyy", "dob_year", "dob_month", "dob_day", "NameAddress", "hin", "hinc", "hinversion", "hc_type", "hc_renew_date", "chartno", "phone",
		"phone2", "cell", "phone_extension", "phone2_extension", "age", "age_in_months", "ageComplex", "ageComplex2", "sex", "She_He", "him_her", "his_her ",
		"sin", "date_joined", "partner_nameL", "partner_nameF", "partner_dob", "partner_dob2", "partner_hin ", "partner_phone ", "medical_history",
		"medical_history_ext", "other_medications_history", "other_medications_history_ext", "social_family_history", "social_family_history_ext",
		"ongoingconcerns", "ongoingconcerns_ext", "riskfactors", "riskfactors_ext", "reminders", "reminders_ext ", "risk_factors_json",
		"family_history_json", "dxregistry", "OHIPdxCode", "allergies_des", "allergies_des_no_archived", "recent_rx", "today_rx", "current_rx",
		"current_rx_lt", "druglist_generic", "druglist_trade", "druglist_line", "latest_echart_note", "todays_notes", "todays_notes_ext",
		"document_list", "onGTPAL", "onEDB ", "bcGTPAL ", "bcEDD", "doctor", "doctor_provider_no", "doctor_ohip_no", "doctor_specialty_code",
		"doctor_cpsid", "doctor_title", "provider_name", "provider_name_first_init", "doctor_work_phone", "doctor_signature", "appt_provider_name",
		"appt_provider_id", "appt_no", "appt_date", "appt_time", "appt_end_time", "appt_provider_ohip_no", "appt_provider_cpsid", "next_appt_provider_id",
		"next_appt_provider_name", "next_appt_date", "next_appt_time", "nextf_appt_date", "referral_name", "referral_Last_name", "referral_first_name",
		"referral_address", "dr_referral_name", "referral_no", "referral_phone", "referral_fax", "bc_referral_name ", "bc_referral_address", "bc_referral_phone",
		"bc_referral_fax ", "bc_referral_no", "clinic_name", "clinic_phone", "clinic_fax", "clinic_label", "clinic_addressLine", "clinic_addressLineFull",
		"clinic_address", "clinic_city", "clinic_province", "clinic_postal", "dtap_immunization_date", "flu_immunization_date"
		];
	/* Juno list
        var oscarDatabaseTags = [
            "today", "time", "appt_date", "appt_start_time", "appt_end_time", "appt_location",
            "next_appt_date", "next_appt_time", "nextf_appt_date", "next_appt_location", "current_form_id", "current_form_data_id",
            "current_user", "current_user_fname_lname", "current_user_ohip_no", "current_user_specialty", "current_user_specialty_code",
            "current_user_cpsid", "current_user_id", "current_user_signature", "current_logged_in_user", "current_logged_in_user_address",
            "current_logged_in_user_fax", "current_logged_in_user_work_phone", "current_logged_in_user_roles", "current_logged_in_user_type",
            "current_logged_in_user_id", "current_user_takno", "current_logged_in_user_takno", "patient_name", "first_last_name",
            "patient_nameL", "patient_nameF", "patient_alias", "patient_id", "label", "address", "addressline", "address_street_number_and_name",
            "province", "city", "postal", "dob", "dobc", "dobc2", "dobc3", "dob_year", "dob_month", "dob_day", "NameAddress",
            "hin", "hinc", "hinversion", "hc_type", "hc_renew_date", "chartno", "phone", "phone2", "cell", "phone_extension",
            "phone2_extension", "age", "age_in_months", "ageComplex", "ageComplex2", "sex", "sin", "licensed_producer_by_demographic",

            "licensed_producer2_by_demographic", "licensed_producer_address_name", "licensed_producer_address_name_list",
            "licensed_producer_full_address", "licensed_producer_full_address_list", "multisite_name_list", "multisite_fax_list",
            "multisite_phone_list", "multisite_full_address_list", "multisite_address_list", "multisite_city_list", "multisite_province_list",
            "multisite_postal_list", "medical_history", "other_medications_history", "social_family_history", "ongoingconcerns",

            "reminders", "risk_factors", "family_history", "risk_factors_json", "family_history_json", "dxregistry", "OHIPdxCode",
            "allergies_des", "allergies_des_no_archived", "recent_rx", "today_rx", "druglist_generic", "druglist_trade",
            "druglist_line", "latest_echart_note", "onGTPAL", "onEDB", "bcGTPAL", "bcEDD", "doctor", "doctor_provider_no",
            "doctor_ohip_no", "doctor_specialty_code", "doctor_cpsid", "appt_provider_cpsid", "appt_provider_specialty",
            "doctor_title", "provider_name", "provider_name_first_init", "provider_specialty", "doctor_work_phone", "doctor_fax",
            "doctor_signature", "appt_provider_name", "appt_provider_ohip_no", "appt_provider_id", "appt_no", "referral_name",

            "referral_address", "referral_phone", "referral_fax", "referral_no", "bc_referral_name", "bc_referral_address",
            "bc_referral_phone", "bc_referral_fax", "bc_referral_no", "clinic_name", "clinic_phone", "clinic_fax", "clinic_label",
            "clinic_addressLine", "clinic_addressLineFull", "clinic_address", "clinic_city", "clinic_province", "clinic_postal",
            "clinic_multi_phone", "clinic_multi_fax", "_eform_values_first", "_eform_values_last", "_eform_values_first_all_json",
            "_eform_values_last_all_json", "_eform_values_count", "_eform_values_countname", "_eform_values_count_ref",
            "_eform_values_countname_ref", "_eform_values_count_refname", "_eform_values_countname_refname", "_other_id",
            "dtap_immunization_date", "flu_immunization_date", "fobt_immunization_date", "mammogram_immunization_date",
            "pap_immunization_date", "cytology_no", "guardian_label", "guardian_label2", "email", "service_date", "practitioner",

            "ref_doctor", "fee_total", "payment_total", "refund_total", "balance_owing", "bill_item_number", "bill_item_description",
            "bill_item_service_code", "bill_item_qty", "bill_item_dx", "bill_item_amount", "urine_tox_test_json", "methadone_induction_assessment_json",
            "who_measurements", "family_doctor_name", "family_doctor_last_name", "family_doctor_address", "family_doctor_phone",

            "family_doctor_fax", "family_doctor_no", "bc_family_doctor_name", "bc_family_doctor_address", "bc_family_doctor_phone",
            "bc_family_doctor_fax", "bc_family_doctor_no", "roster_status"
        ];
	*/

        var $globalSelectedElement = null;
        var $mouseTargetElement = null;
        var currentMousePos = {
            x: -1,
            y: -1
        };
        var signaturePadLoaded = false;

        /** returns the input string with all non alpha-numeric characters removed */
        function stripSpecialChars(string) {
            return string.replace(/[^a-z0-9\s]/gi, '');
        }

        /** HTML-encodes a string for safe insertion into HTML content (e.g. title tags) */
        function escapeHtmlText(value) {
            var htmlEntities = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#039;' };
            return String(value).replace(/[&<>"']/g, function(match) { return htmlEntities[match]; });
        }

        function destroy_gen_widgets($elementSelector) {
            $elementSelector.find(".gen-resizable").resizable("destroy").removeClass("gen-resizable").addClass("gen-resize-destroyed");
            $elementSelector.find(".gen-draggable").draggable("destroy").removeClass("gen-draggable").addClass("gen-draggable-destroyed");
            $elementSelector.find(".gen-droppable").droppable("destroy").removeClass("gen-droppable").addClass("gen-droppable-destroyed");
        }

        function undestroy_gen_widgets($elementSelector) {
            $elementSelector.find(".gen-draggable-destroyed").each(function() {
                makeDraggable($(this), false, ".gen-layer1, .gen-layer2, .gen-layer3");
                $(this).removeClass("gen-draggable-destroyed");
            });
            $elementSelector.find(".gen-resize-destroyed").each(function() {
                makeResizable($(this));
                $(this).removeClass("gen-resize-destroyed");
            });
            $elementSelector.find(".gen-droppable-destroyed").each(function() {
                makeDroppable($(this), "divHighlight", ".gen-layer2, .gen-layer3", true);
                $(this).removeClass("gen-droppable-destroyed");
            });
        }

        function getOscarDBTags() {
            var dbTagList = null;
            if (runStandaloneVersion) {
                dbTagList = oscarDatabaseTags.sort()
            } else {

                getMeasures(); //get measurementList

                $.ajax({
                    type: "GET",
                    url: OSCAR_EFORM_SEARCH_URL + 'databaseTags',
                    dataType: 'json',
                    async: false,
                    success: function(data) {
                        var status = data.status;
                        if (status === "SUCCESS") {
                            dbTagList = data.body;
                        }
                    },
                    error: function(jqXHR, textStatus, errorThrown) {
                        console.error("Failed to load database tags:", textStatus, errorThrown);
                    }
                });
            }
            return dbTagList ? dbTagList.sort() : [];
        }

        function addOscarImagePath(string) {
            if (!runStandaloneVersion) {
                //alert("native")
                // remove the oscar loading path
                // have to do escape for regex because of changing context path
                var regexFixed = OSCAR_DISPLAY_IMG_SRC.replace(/\//g, "\\/").replace(/\./g, "\\.").replace(/\?/g, "\\?");
                //string = string.replace(new RegExp(regexFixed, "g"), "${oscar_image_path}");
                string = string.replace(new RegExp(regexFixed, "g"), "$" + "{oscar_image_path}");
            } else {
                //alert("stand alone")
                string = string.replace(/(img.*?)src\s*=\s*(\"|\')(?!data:image\/png;base64,)/gi, "$1src=$2$" + "{oscar_image_path}"); // template marker replaced at runtime
            }
            return string;
        }

        function removeOscarImagePath(string) {
            if (!runStandaloneVersion) {
                var regexFixed = OSCAR_DISPLAY_IMG_SRC.replace(/\//g, "\\/").replace(/\./g, "\\.").replace(/\?/g, "\\?");
                return string.replace(/.(%7B|\{)oscar_image_path(%7D|\})/gi, OSCAR_DISPLAY_IMG_SRC);
            } else {
                return string.replace(/\$(%7B|\{)oscar_image_path(%7D|\})/gi, '');
            }
        }
        /** add or remove the current element from the DOM if it doesn't match the given state */
        function toggleElement($root, $element, state) {
            var attached = $.contains(document.body, $element.get(0)); // .get(0) will get the first instance

            if (!state && attached) {
                $element.detach();
            } else if (state && !attached) {
                $root.append($element);
            }
        }

        function addHiddenElements(include_fax) {
            var $patientGender = $("#PatientGender");
            var $inputForm = $("#inputForm");
            var count = $inputForm.find(GENDER_PRECHECK_CLASS_SELECTOR).length;
            if ($patientGender.get(0) == null) {
                $patientGender = $("<input>", {
                    type: "hidden",
                    id: "PatientGender",
                    name: "PatientGender"
                }).attr('oscarDB', 'sex');
            }
            toggleElement($inputForm, $patientGender, (count > 0));

            var stamps = $inputForm.find('.stamp').length;

			var $doctor = $("#DoctorName");
			if ($doctor.get(0) == null) {
				$doctor = $("<input>", {
					type: "hidden",
					id: "DoctorName",
					name: "DoctorName"
				}).attr('oscarDB', 'doctor');
			}
            toggleElement($inputForm, $doctor, (stamps > 0));

			var $current_user = $("#CurrentUserName");
			if ($current_user.get(0) == null) {
				$current_user = $("<input>", {
					type: "hidden",
					id: "CurrentUserName",
					name: "CurrentUserName"
				}).attr('oscarDB', 'current_user');
			}
            toggleElement($inputForm, $current_user, (stamps > 0));


			var $user_id = $("#user_id");
			if ($user_id.get(0) == null) {
				$user_id = $("<input>", {
					type: "hidden",
					id: "user_id",
					name: "user_id"
				}).attr('oscarDB', 'current_user_id');
			}
            toggleElement($inputForm, $user_id, (stamps > 0));

			var $user_ohip = $("#user_ohip_no");
			if ($user_ohip.get(0) == null) {
				$user_ohip = $("<input>", {
					type: "hidden",
					id: "user_ohip_no",
					name: "user_ohip_no"
				}).attr('oscarDB', 'current_user_ohip_no');
			}
            toggleElement($inputForm, $user_ohip, (stamps > 0));

			var $doctor_no = $("#doctor_no");
			if ($doctor_no.get(0) == null) {
				$doctor_no = $("<input>", {
					type: "hidden",
					id: "doctor_no",
					name: "doctor_no"
				}).attr('oscarDB', 'doctor_provider_no');
			}
            toggleElement($inputForm, $doctor_no, (stamps > 0));

			var setTickler = $('#setTickler').is(':checked');
            var $ticklerMD = $("#tickler_send_to");
            if ($ticklerMD.get(0) == null) {
                $ticklerMD = $("<input>", {
					type: "hidden",
					id: "tickler_send_to",
					name: "tickler_send_to"
				}).attr('oscarDB', 'doctor_provider_no ');
            }
            toggleElement($inputForm, $ticklerMD, setTickler);

			var setTickler = $('#setTickler').is(':checked');
            var $ticklerPt = $("#tickler_patient_id");
            if ($ticklerPt.get(0) == null) {
                $ticklerPt = $("<input>", {
					type: "hidden",
					id: "tickler_patient_id",
					name: "tickler_patient_id"
				}).attr('oscarDB', 'patient_id');
            }
            toggleElement($inputForm, $ticklerPt, setTickler);

			var $fax_no = $("#fax_no");
			if ($fax_no.get(0) == null) {
				$fax_no = $("<input>", {
					type: "hidden",
					id: "fax_no",
					name: "fax_no"
				});
			}
			// A form that already has a number must take the one now shown in the editor, or faxes from it
			// keep going to the old one.
			$fax_no.attr('value', defaultFaxNo);
            toggleElement($inputForm, $fax_no, (defaultFaxNo.length >1) );

            var $faxControl = $("#faxControl");
            if ($faxControl.get(0) == null) {
                $faxControl = $("<div>", {
                    id: "faxControl"
                })
            }
            toggleElement($("#BottomButtons"), $faxControl, include_fax);
        }
        /** this function writes input values into the html, to ensure html/jQuery value synchronization */
        function write_values_to_html() {
            var $input_elem = $(".input_elements");
            // preserve checkbox checked state, since jquery does not modify html
            $input_elem.find("input[type=checkbox]").each(function(index) {
                if ($(this).is(':checked')) {
                    $(this).attr('checked', "checked");
                } else {
                    $(this).removeAttr("checked");
                }
            });
            // A select's live selection is not reflected in its serialized markup.
            $input_elem.find("select.pdf-choice option").each(function() {
                this.toggleAttribute("selected", this.selected);
            });
            // preserve text info, since jquery does not modify html
            $input_elem.find("input[type=text]").each(function(index) {
                if ($(this).val() && $(this).val().length > 0) {
                    $(this).attr("value", $(this).val());
                } else {
                    $(this).removeAttr("value");
                }
            });
            $input_elem.find("textarea").each(function(index) {
                if ($(this).val() && $(this).val().length > 0) {
                    $(this).text($(this).val());
                } else {
                    $(this).text("");
                }
            });
        }


        function findSelectedFunctions(string2parse){
            var selected = "\n\tfunction mydclick2(id){}\n\n";

            for (var i = 0; i < functionTitles.length; i++) {
                if (string2parse.includes(functionTitles[i])) {
                    selected += "\t" + functionCode[i] + "\n\n"
                }
            }

            return selected;
        }

        function serializeTemplate(container, pdfPages) {
            var template = container.cloneNode(true);
            template.querySelectorAll('input[name="CSRF-TOKEN" i]').forEach(function (input) {
                input.remove();
            });
            var exportedButtons = {
                'visualEditor.submit': 'onEformSubmit();',
                'visualEditor.print': 'onEformPrint()',
                'visualEditor.printSubmit': 'onEformPrintSubmit();'
            };
            template.querySelectorAll('[data-on-click]').forEach(function (el) {
                var action = el.getAttribute('data-on-click');
                if (Object.prototype.hasOwnProperty.call(exportedButtons, action)) {
                    setExportedFormHandler(el, 'onclick', exportedButtons[action]);
                }
                el.removeAttribute('data-on-click');
            });
            template.querySelectorAll('[data-editor-dblclick]').forEach(function (el) {
                el.removeAttribute('data-editor-dblclick');
            });
            return pdfPages ? window.pdfEditor.serialize(template, pdfPages, container) : template.innerHTML;
        }

        function generate_eform_source_html(escapeHtml, include_fax, pdfPages) {
            write_values_to_html();

            var $input_elements = $(".input_elements");
            var $eform_container = $("#eform_container");
            var htmlElements = document.getElementById('eform_container');

            var include_stamp = Boolean($eform_container.find(".stamp").length > 0);
            var include_signature = Boolean($eform_container.find(".signature_data").length > 0);
            var include_xbox = Boolean($eform_container.find(XBOX_INPUT_SELECTOR).length > 0);
            var include_link = Boolean(htmlElements.innerHTML.includes('LinkXBoxfunction'));
            var include_radio = Boolean($eform_container.find(".cradio").length > 0 || include_link);
			var include_gender = Boolean($eform_container.find(GENDER_PRECHECK_CLASS_SELECTOR).length > 0);
			var include_allno = Boolean($eform_container.find(".all-no-button2").length > 0);
			var include_date = Boolean($eform_container.find(".hasDatepicker").length > 0);
			var include_standAlone = $('#standAlone').is(':checked');
			var include_tickler = $('#setTickler').is(':checked');


            console.log("detecting " + $eform_container.find(".xBox").length + " xBox, " +  $eform_container.find(".cradio").length + " radio boxes, " + $eform_container.find(".stamp").length + " stamps and " + $eform_container.find(".signature_data").length + " canvas signatures");

            if ($globalSelectedElement) $globalSelectedElement.removeClass("selectedHighlight");
            $globalSelectedElement = null;
            destroy_gen_widgets($input_elements);
            addHiddenElements(include_fax);
            // detatch elements so they are not added to generated code
            var detached = [];
            $(".gen-snapGuide,.inputOverride,.signature_image").each(function() {
                var $override = $(this);
                var $parent = $override.parent();
                toggleElement($parent, $override, false);
                detached.push([$parent, $override]);
            });
            var loadFunctions = "";

            var source = "<!DOCTYPE html><html><head>";
            source += "\<META http-equiv='Content-Type' content='text/html; charset=UTF-8'\>";
            source += "<title>" + escapeHtmlText(eformName) + "</title>";

            // ------- the eforms generated are currently dependent on jQuery ------
            source += readSourceTemplate('eform_head_jquery_template');

            if (include_date) {
                source += readSourceTemplate('eform_head_date_template');
            }

            if (include_fax) {
                source += readSourceTemplate('eform_head_fax_template');
                if ($('#defaultFaxNo').val().length > 6) { loadFunctions += " setFaxNo();"; }
            }
            if (include_signature) {
                source += readSourceTemplate('eform_head_signature_template');
            }
            if (setSideBar == "on") {
                loadFunctions += " openNav();";
            }

            source += "<style>";

            var baseStyle = document.getElementById('eform_style'); //base style
            var shapeStyles = document.getElementById('eform_style_shapes');
			var signatureStyles = document.getElementById('eform_style_signature');
            var stampStyles = document.getElementById('stamp_style');
			var sidenavStyles = document.getElementById('sidenav_style');
			var radioStyles = document.getElementById('radio_style');
			var allnoStyles = document.getElementById('allno_style');
			var xboxStyles = document.getElementById('xbox_style');

            var script = document.getElementById('eform_script'); //base javascript
            var standAlone_script = document.getElementById('standAlone_script');
			var date_script = document.getElementById('date_script');
			var xbox_script = document.getElementById('xbox_script');
			var gender_script = document.getElementById('gender_script');
			var allno_script = document.getElementById('allno_script');
			var radio_script = document.getElementById('radio_script');
            var signature_script = document.getElementById('signature_script');
            var stamp_script = document.getElementById('stamp_script');
            var faxno_script = document.getElementById('faxno_script');
            var link_script = document.getElementById('link_script');

			// style ORDER is important!
            source += baseStyle.innerHTML;
            if ($eform_container.find(".circle,.square-rounded,.square").length > 0) {
                source += shapeStyles.innerHTML;
            }
            if (include_allno) {
                source += allnoStyles.innerHTML;
            }
            if (setSideBar == "on") {
                source += sidenavStyles.innerHTML;
            }
            if (include_xbox) {
                source += xboxStyles.innerHTML;
            }
            if (include_radio) {
                source += radioStyles.innerHTML;
            }
            if (include_stamp) {
                source += stampStyles.innerHTML;
            }
            if ($eform_container.find(".signaturePad").length > 0) {
                source += signatureStyles.innerHTML;
            }
            source += "</style>"
            source += readSourceTemplate("eform_script_open_tag") + script.innerHTML;  //base javascript
			if (include_standAlone) {
                source += standAlone_script.innerHTML;
				loadFunctions += " reImg(); disableButtons();";
            }
			if (include_date) {
                source += date_script.innerHTML;
				loadFunctions += " initCalendar();";
            }
			if (include_xbox) {
                source += xbox_script.innerHTML;
				loadFunctions += " initXBoxes();";
            }
			if (include_gender) {
                source += gender_script.innerHTML;
                loadFunctions += " initPrecheckedCheckboxes();";
            }
            if (include_radio) {
			    source += radio_script.innerHTML;
            }
            if (include_link) {
			    source += link_script.innerHTML;
            }
			if (include_allno) {
                source += allno_script.innerHTML;
                loadFunctions += " initAllNo();";
            }
            if (include_signature) {
                source += signature_script.innerHTML;
            }
            if ($('#defaultFaxNo').val().length > 6) {
                source += faxno_script.innerHTML;
            }
            if (include_stamp) {
                source += stamp_script.innerHTML;
                loadFunctions += " signForm()";
            }
            source += findSelectedFunctions(htmlElements.innerHTML) + readSourceTemplate('eform_body_open_template').replace('{{LOAD_FUNCTIONS}}', loadFunctions);
            if (setSideBar == "on") {
                source += readSourceTemplate('eform_sidebar_template');
            }

            source += "<div id='eform_container' " + "style='max-width: " + eFormPageWidth + "px'>";
            // Substitute the final image filenames before calculating the visual fingerprint.
            source += serializeTemplate(htmlElements, pdfPages);

            source += "</div></body></html>";
            source = addOscarImagePath(source);
            source = source.replace(/>\s*</g, ">\n<");
            // Last, over the finished markup: the marker's fingerprint covers every other byte.
            source = stampVisualEditorMarker(source);
            //now we need to escape the html special chars
            if (escapeHtml) {
                var htmlChars = { '&': '&amp;', '<': '&lt;', '>': '&gt;' };
                source = source.replace(/[&<>]/g, function(match) { return htmlChars[match]; });
                //now we add <pre> tags to preserve whitespace
                source = "<pre>" + source + "</pre>";
            }
            undestroy_gen_widgets($input_elements);
            dragAndDropEnable(false);

            for (var i = 0; i < detached.length; i++) {
                toggleElement(detached[i][0], detached[i][1], true);
            }
            return source;
        }

        function showSource(include_fax) {
            var source = generate_eform_source_html(true, include_fax);
            // Use a Blob URL to load the content into a new window, avoiding document.write
            // with DOM-sourced HTML (CodeQL: DOM text reinterpreted as HTML).
            var blob = new Blob([source], {type: 'text/html;charset=UTF-8'});
            var url = URL.createObjectURL(blob);
            // Revoke the blob URL after BLOB_URL_REVOKE_TIMEOUT_MS as a safety fallback (handles popup-blocked case too)
            var revokeTimer = setTimeout(function() { URL.revokeObjectURL(url); }, BLOB_URL_REVOKE_TIMEOUT_MS);
            var sourceWindow = window.open(url, 'Source of page', 'height=800,width=800,scrollbars=1,resizable=1');
            if (sourceWindow) {
                sourceWindow.opener = null;
                // Revoke as soon as the page has loaded to free memory earlier
                sourceWindow.addEventListener('load', function() {
                    clearTimeout(revokeTimer);
                    URL.revokeObjectURL(url);
                });
            } else {
                // Popup was blocked — revoke immediately
                clearTimeout(revokeTimer);
                URL.revokeObjectURL(url);
            }
            if (sourceWindow && window.focus) sourceWindow.focus();
        }

        function download(text, name, type) {
            var a = document.createElement("a");
            var file = new Blob([text], {
                type: type
            });
            a.href = URL.createObjectURL(file);
            a.download = name;
            // create mouse event for initiating the download
            var event = document.createEvent("MouseEvents");
            event.initMouseEvent(
                "click", true, false, window, 0, 0, 0, 0, 0, false, false, false, false, 0, null
            );
            a.dispatchEvent(event);
        }

        function downloadSource(include_fax) {
            var name = stripSpecialChars(eformName).replace(/\s/g, "_") + '.html';
            return download(generate_eform_source_html(false, include_fax), name, 'text/html');
        }

        /** Save the eform html as a new or updated eform asynchronously without blocking the UI thread. */
        function saveToOscarEforms(include_fax) {
            if (eformLoadPending) {
                // Not attached to the stored form yet: saving now would create a copy of it.
                custom_alert(EFORM_I18N.alertLoadPending);
                return;
            }
            if (eformSavePending) {
                return;
            }
            var savedName = eformName;
            var savedFid = eFormFid;
            var pdfPages = window.pdfEditor ? {} : null;
            var eformCode = generate_eform_source_html(false, include_fax, pdfPages);
            var hasPages = pdfPages && Array.isArray(pdfPages.names) && pdfPages.names.length > 0;
            var url = OSCAR_EFORM_ENTITY_URL + ((savedFid > 0) ? savedFid + "/" : "") + (hasPages ? "pdf-pages" : "json");
            var type = (savedFid > 0) ? "PUT" : "POST";
            var $saveBtn = $("#saveToOscarButton");

            eformSavePending = true;
            $saveBtn.prop("disabled", true);
            if ($saveBtn.length && $saveBtn.hasClass("ui-button")) {
                $saveBtn.button("disable");
            }

            $.ajax({
                type: type,
                url: url,
                contentType: "application/json; charset=utf-8",
                dataType: 'json',
                async: true,
                data: JSON.stringify({
                    "id": savedFid,
                    "formName": savedName,
                    "formHtml": eformCode,
                    "baseFormName": savedFid > 0 ? eFormBaseName : undefined,
                    "baseFingerprint": savedFid > 0 ? eFormBaseFingerprint : undefined,
                    "pdfPages": hasPages ? pdfPages : undefined
                }),
                complete: function() {
                    eformSavePending = false;
                    $saveBtn.prop("disabled", false);
                    if ($saveBtn.length && $saveBtn.hasClass("ui-button")) {
                        $saveBtn.button("enable");
                    }
                },
                success: function(data) {
                    console.info(data);
                    var status = data.status;
                    if (status === "SUCCESS") {
                        eFormBaseName = savedName;
                        eFormBaseFingerprint = eformFingerprint(eformCode);
                        if (pdfPages) window.pdfEditor.saved(pdfPages);
                        custom_alert(EFORM_I18N.alertSaveSuccessful);
                        setEformId(data.body.id);
                        // Saved here, so it now carries the marker: no longer a converted form.
                        showEditingBanner(data.body.id, false);
                    } else {
                        custom_alert(data.error.message);
                    }
                },
                error: function(jqXHR, textStatus, errorThrown) {
                    console.error("Failed to save eForm:", textStatus, errorThrown);
                    custom_alert(EFORM_I18N.alertSaveFailure);
                }
            });
        }

        /** make the given element draggable */
        function makeDraggable($element, cloneable, stackClasses) {
            $element.draggable({
                appendTo: "body",
                revert: "invalid",
                revertDuration: 500,
                stack: stackClasses,
                scroll: false,
                snap: ".gen-snapLine:visible",
                snapMode: "inner",
                snapTolerance: 10 // ".gen-snapLine:visible" 10
           });
            if (cloneable) {
                $element.draggable("option", "helper", "clone");
                $element.addClass("gen-cloneable");
            }
            $element.addClass("gen-draggable");
        }
        /** make the given element resizable */
        function makeResizable($element) {
            $element.resizable({
                aspectRatio: ($element.find(':checkbox').length > 0),
                containment: "#inputForm"
            });
            $element.resizable("disable");
            $element.addClass("gen-resizable");
        }
        /** make the given element accept draggable elements */
        function makeDroppable($element, hoverClasses, acceptClasses, greedy) {
            $element.droppable({
                accept: acceptClasses,
                hoverClass: hoverClasses,
                greedy: greedy,
                drop: function(event, ui) {
                    dropOnForm(ui, $(this));
                }
            });
            $element.addClass("gen-droppable");
        }

        function makeSignatureCanvas($element) {

            var $canvasFrame = $element.children(".canvas_frame");
            var $clearBtn = $element.children(".clearBtn");
            var canvas = $canvasFrame.children("canvas").get(0);
            var $data = $canvasFrame.children(".signature_data");
            var src = $data.val();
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

            if (signaturePadLoaded) {
                if ($img) $img.hide();
                console.info("loading editable signature pads");
                var updateSlaveSignature = function(src_canvas, dest_canvas) {
                    // write to the destination with image scaling
                    var dest_context = dest_canvas.getContext("2d");
                    dest_context.clearRect(0, 0, dest_canvas.width, dest_canvas.height);
                    dest_context.drawImage(src_canvas, 0, 0, dest_canvas.width, dest_canvas.height);
                };
                var setCanvasSize = function() {
                    canvas.width = $element.width();
                    canvas.height = $element.height();
                    $element.trigger("signatureChange");
                };
                // initialize the signature pad
                var signPad = new SignaturePad(canvas, {
                    minWidth: 2,
                    maxWidth: 4,
                    onEnd: function() {
                        $element.trigger("signatureChange");
                    }
                });
                // load the image data to the canvas ofter initialization
                if (src != null && src != "") {
                    signPad.fromDataURL(src);
                } else {
                    setCanvasSize();
                }
                // so that the signature image resizes correctly in generator
                $element.on("resize", setCanvasSize);

                // define a custom update trigger action. this allows the eform to store the signature.
                $element.on("signatureChange", function() {
                    var dataUrl = signPad.toDataURL();
                    $data.val(dataUrl);
                    if (!$img) {
                        $img = $("<img>", { src: dataUrl, alt: "signature", class: "signature_image" });
                        $img.appendTo($canvasFrame).hide();
                    } else {
                        $img.prop('src', dataUrl);
                    }
                    if ($element.attr('slaveSigPad')) {
                        var $slavePad = $("#" + $element.attr('slaveSigPad')); // get slave pad by id
                        updateSlaveSignature(canvas, $slavePad.find("canvas").get(0));
                        $slavePad.trigger("signatureChange"); // be careful of infinite loops
                    }
                    return false;
                });
                // init the clear button
                $clearBtn.on('click', function() {
                    signPad.clear();
                    $element.trigger("signatureChange");
                    return false;
                });
            }
            // not loaded so not using the canvas, show signature as an image instead.
            else {
                if ($img) $img.show();
            }
        }

        function createBasicDraggableDiv(widgetId, width, height, customClasses) {
            return $("<div>", {
                id: widgetId,
                class: "gen-widget " + customClasses,
                width: width + "px",
                height: height + "px"
            });
        }

        function createInputOverrideDiv() {
            return $("<div>", {
                class: "inputOverride"
            });
        }

        function addDraggableInputType($parent, widgetId, type, width, height, customClasses) {
            var $widget = createBasicDraggableDiv(widgetId, width, height, customClasses + " gen-layer3");

            if (type === "textarea") {  // TODO is resizing still a bit buggy
                $widget.append($("<textarea>", {
                    css: {
                        resize: 'none'
                    },
                    class: 'gen_input' //2020-May-14
                }));
            } else {
                $widget.append($("<input>", {
                    type: type,
                    class: 'gen_input'
                }));
            }
            $widget.append(createInputOverrideDiv());
            $parent.append($widget);

            makeDraggable($widget, true, ".gen-layer1, .gen-layer2, .gen-layer3");
            return $widget;
        }

        function addDraggableShape($parent, widgetId, width, height, customClasses) {
            var $widget = createBasicDraggableDiv(widgetId, width, height, customClasses + " gen-layer2");
            $parent.append($widget);
            makeDraggable($widget, true, ".gen-layer1, .gen-layer2");
            makeDroppable($widget, "divHighlight", ".gen-layer2, .gen-layer3", true);
            return $widget;
        }

        function addDraggableLabel($parent, widgetId, text, customClasses) {
            var $widget = $("<label>", {
                id: widgetId,
                class: "gen-widget gen-layer3 ui-widget-content " + customClasses,
                text: text,
                value: text
            });
            $parent.append($widget);
            makeDraggable($widget, true, ".gen-layer1, .gen-layer2, .gen-layer3");

            return $widget;
        }

        function addDraggableImage($parent, widgetId, width, height, src, customClasses) {  // TODO something missing in the implimentation
            var $widget = createBasicDraggableDiv(widgetId, width, height, customClasses + " gen-layer3");
            var imgClass = "";
            if (isValidImageSrc(src)) {
                $widget.append($("<img>", {
                    src: src,
                    alt: "image",
                    width: "100%",
                    height: "100%"
                }));
            } else {
                $widget.append($("<span>").text("Image could not be loaded (invalid source)").css({color: 'red', fontSize: '0.8em', padding: '4px'}));
            }

            $parent.append($widget);
            makeDraggable($widget, true, ".gen-layer1, .gen-layer2");
			console.log("created widget "+widgetId);
            return $widget;
        }

        function addDraggableStamp($parent, widgetId, width, height, src, customClasses) {  // May 1, 2024  TO DO buggy on resize/drag
            var $widget = createBasicDraggableDiv(widgetId, width, height, customClasses + " gen-layer3");
            var imgClass = "";
            var $img = $("<img>", {
                src: src,
                alt: "stamp",
                width: "100%",
                height: "100%",
                class: "stamp"
            });
            setExportedFormHandler($img[0], 'onclick', 'toggleMe(this);');
            $img.on("error", function() {
                if (this.src.indexOf("BNK.png") === -1) {
                    this.src = getBlankSignatureStampSrc();
                }
            });
            $widget.append($img);
            $parent.append($widget);
            makeDraggable($widget, true, ".gen-layer1, .gen-layer2");
			console.log("created widget "+widgetId);
            return $widget;
        }

        function addDraggableSignaturePad($parent, widgetId, width, height, customClasses) {
            var $widget = createBasicDraggableDiv(widgetId, width, height, customClasses + " gen-layer3");

            var $canvas = $("<canvas>");
            var $canvasData = $("<input>", {
                type: "hidden",
                class: "signature_data"
            });
            var $clearBtn = $("<button>", {
                type: "button",
                text: "clear",
                class: "clearBtn DoNotPrint"
            });
            var $flex = $("<div>", {
                class: "canvas_frame"
            });
            $flex.append($canvas).append($canvasData);
            $widget.append($flex).append($clearBtn);
            $flex.append(createInputOverrideDiv());
            $parent.append($widget);
            makeDraggable($widget, true, ".gen-layer1, .gen-layer2");
            return $widget;
        }

        /** generate a unique id for new input elements. */
        function getUniqueId(baseId) {
            var i = 1;
            // if you max this out your eForm is too big anyways
            while (i < 99999) {
                //var returnId = baseId + i;
                var returnId = baseId + myunique + i;  //2021-Jan-10

                if (!document.getElementById(returnId)) {
                    return returnId;
                }
                i++;
            }
            console.error("unique ID generation failed");
            return undefined;
        }
        /** create a copy of the draggable element at the given position
         * the clone will not be re-cloneable, and will be given a generated name/id */
        function cloneDraggableAt($newParent, position, $toClone) {

            var $newDraggable = $toClone.clone();
            var id = getUniqueId(baseWidgetName);
            $newDraggable.attr("id", id);
            //$newDraggable.attr("name", id);
            $newDraggable.removeClass("gen-cloneable");
            $newDraggable.appendTo($newParent);
            $newDraggable.css(position);
            // clone is made draggable with all options except the helper.
            $newDraggable.draggable($toClone.draggable("option"));
            $newDraggable.draggable("option", "helper", false);

            // inputs must all have id's and names to work in oscar
            $newDraggable.children(":input").each(function() {
                var id = getUniqueId(baseInputName);
                $(this).attr({
                    id: id,
                    //title: "NewBox",  //2020-May-14
                    //oscarDB: "e$last#"+id, //2023-May-04
                    name: id
                });
                mydraginput(this)
            });
            // init signature pads when cloning
            if ($newDraggable.hasClass("signaturePad")) {
                // inputs must all have id's and names to work in oscar
                $newDraggable.find(".signature_data").each(function() {
                    var id = getUniqueId(baseSignatureDataName);
                    $(this).attr({
                        id: id,
                        name: id
                    });
                });
                makeSignatureCanvas($newDraggable);
            }
            setNoborderStyle($newDraggable.find(XBOX_INPUT_SELECTOR), xboxBordersVisibleState);
            setNoborderStyle($newDraggable.find(TEXT_INPUT_SELECTOR), textBordersVisibleState);
            return $newDraggable;
        }
        /** recursively clone widget elements and attach them to the parent selector */
        function cloneWidgetAt($newParent, position, $toClone) {
            var isResizable = $toClone.data('uiResizable');
            var $childWidgets = $toClone.children(".gen-widget");
            // remove resizable to prevent errors
            if (isResizable) {
                $toClone.resizable("destroy").removeClass("gen-resizable");
            }
            // clone the element
            var $clone = cloneDraggableAt($newParent, position, $toClone);
            //remove duplicated children elements (they won't be draggable etc)
            $clone.children(".gen-widget").remove();
            // clone all child widgets and attach them to the new clone
            $childWidgets.each(function() {
                var xPos = Math.round($(this).position().left); //2024-May-01
                var yPos = Math.round($(this).position().top); //2024-May-01
                var pos = {
                    top: yPos,
                    left: xPos,
                    position: "absolute"
                };
                cloneWidgetAt($clone, pos, $(this));
            });
            if (isResizable) {
                makeResizable($toClone); //re-enable the resizable
            }
            makeResizable($clone); //make clone resizable
            if ($toClone.data('uiDroppable')) {
                $clone.droppable($toClone.droppable("option"));
            }
            return $clone;
        }

        /** drop a draggable object onto a droppable object, and clone/update the draggable parent */
        function dropOnForm(ui, $new_parent) {
            var $draggable = $(ui.draggable);
            var $old_parent = $draggable.parent();

            if ($draggable.hasClass("gen-cloneable")) {
                var xPos = Math.round(ui.helper.offset().left - $new_parent.offset().left); //2024-May-01
                var yPos = Math.round(ui.helper.offset().top - $new_parent.offset().top); //2024-May-01
                var pos = {
                    top: yPos,
                    left: xPos,
                    position: "absolute"
                };
                cloneWidgetAt($new_parent, pos, $draggable);
            } else if (!($new_parent.is($old_parent))) {
                var xPos = Math.round($old_parent.offset().left + ui.helper.position().left - $new_parent.offset().left); //2024-May-01
                var yPos = Math.round($old_parent.offset().top + ui.helper.position().top - $new_parent.offset().top); //2024-May-01
                var pos = {
                    top: yPos,
                    left: xPos,
                    position: "absolute"
                };
                $draggable.appendTo($new_parent).css(pos);

            }
        }
        /** set up a simple fixed size frame div */
        function createTrashFrame() {
            return $("<div>", {
                class: "gen-trash_frame"
            });
        }
        /** set up a simple frame div */
        function createStitchFrame() {
            return $("<div>", {
                class: "gen-stitch_frame"
            });
        }
        /** set up a drop down menu with the items from the options Array */
        function addSelectMenu($rootElement, menuId, label, optionsArr, valuesArr) {
            var $select = $("<select>", {
                id: menuId
            });
            for (var i = 0; i < optionsArr.length; i++) {
                $option = $("<option>").text(optionsArr[i]);
                if (valuesArr) {
                    $option.attr('value', valuesArr[i])
                }
                $select.append($option);
            }
            $rootElement.append($("<label>", {
                for: menuId,
                text: label
            }));
            $rootElement.append($select);
            $select.selectmenu().selectmenu("menuWidget").addClass("gen-selectOverflow");
            return $select;
        }

        /** set up a spinner html with the given id, label, and value
         * call the spinner() initializer after this method */
        function createSpinnerElem(spinnerId, label, value) {
            return $("<p>")
                .append($("<label>", {
                    for: spinnerId,
                    text: label
                }))
                .append($("<input>", {
                    id: spinnerId,
                    name: spinnerId,
                    value: value
                }));
        }
        /** set up tabs html with the given id and tab names.
         * call the tabs() initializer after this method */
        function addTabs($rootElement, tabBaseId, tabNames) {

            var $root = $("<div>", {
                id: tabBaseId
            });
            var $ul = $("<ul>").appendTo($root);
            var tabs = [];

            for (var i = 0; i < tabNames.length; i++) {
                $ul.append($("<li>")
                    .append($("<a>", {
                        href: "#" + tabBaseId + "-" + i,
                        text: tabNames[i]
                    })));
            }
            for (i = 0; i < tabNames.length; i++) {
                var newTab = $("<div>", {
                    id: tabBaseId + "-" + i
                }).appendTo($root);
                tabs.push(newTab);
            }
            $rootElement.append($root);
            $root.tabs();
            return tabs;
        }

        /** creates a labeled fieldset */
        function createFieldset(id, legend) {
            var $fieldset = $("<fieldset>", {
                id: id
            });
            if (legend != null) {
                $fieldset.append($("<legend>", {
                    text: legend
                }));
            }
            return $fieldset;
        }
        /** set up radio control group, allowing for multiple
         * options with only one selected at a time */
        function addRadioGroup($rootElement, baseId, legendName, optionNames) {
            var $fieldset = createFieldset(baseId, legendName);
            var opts = [];

            for (var i = 0; i < optionNames.length; i++) {
                var id = "#" + baseId + "-" + i;
                var $label = $("<label>", {
                    for: id,
                    text: optionNames[i]
                });
                var $input = $("<input>", {
                    id: id,
                    type: 'radio',
                    name: baseId + '-radio',
                    value: i
                });
                $fieldset.append($label).append($input);
                opts.push($input);
            }
            $rootElement.append($fieldset);
            $(opts).checkboxradio({
                icon: false
            });
            $fieldset.controlgroup();

            return $fieldset;
        }
        /** create a confirmation dialogue box element
         *  call jquery dialog constructor on the returned div element selector */
        function createConfirmationDialogueElements(title, message) {
            return $("<div>", {
                title: title,
                class: "gen-alert"
            }).append($("<p>", {
                text: message
            }));
        }


		function cleanOscarTags(data) {
		//  noborderPrint" title="age" oscardb="age" placeholder="
		//  noborderPrint" title="age" oscardb="" "age"="" placeholder="
		//  An unquoted tag runs to the next space or ">", as the server reads it (EFormUtil), so dobc2
		//  and m$BP#value stay whole. The "/" of a closing "/>" is not part of it.
			const regex = /oscarDB=([^\s"'=<>`]+?)(?=\/?>|[\s"'=<`]|$)/gi;
			const replaceStr = 'oscarDB="$1"';
			data = data.replace(regex, replaceStr);
			return data;
		}
		function loadPages($div) {
			// Build a DocumentFragment of wrapper divs whose children are moved
			// from the parsed $div nodes — avoids the .html() read→write roundtrip
			// that CodeQL flags as DOM text reinterpreted as HTML (js/xss-through-dom).
			var fragment = document.createDocumentFragment();
			var pageNo = 1;
			while ($div.find('#page' + pageNo).length) {
				var $page = $div.find('#page' + pageNo);
				var wrapper = document.createElement('div');
				wrapper.id = 'page_' + pageNo;
				wrapper.className = 'page_container ui-droppable';
				wrapper.setAttribute('style', 'width: 800px; height: 1000px;');
				// Move all child nodes (including text/comment nodes) using DOM
				// node-moving rather than serialising to HTML strings.
				// .contents() intentionally includes non-Element nodes to preserve
				// whitespace and avoid re-parsing; this is the correct behaviour.
				$page.contents().each(function() {
					wrapper.appendChild(this);
				});
				fragment.appendChild(wrapper);
				pageNo++;
			}
			return fragment;
		}

        /**
         * Replaces the canvas with the given eForm template.
         *
         * Returns true once the template is on the canvas, false when it cannot be converted. A
         * refusal happens before anything on the page changes (name, fax number, tickler option,
         * canvas), so the editor keeps showing, and saving to, whatever it held before; callers must
         * attach the editor to the stored form's id only on true, or "Update Eform" would overwrite
         * that form with the unrelated canvas (#3166).
         */
        function loadEformData(data) {

            // remove oscar image paths in incoming data
            data = removeOscarImagePath(data);
			//use regex to sanitize foreign imported oscarDb tags
			data = cleanOscarTags(data);

            var importedName = $($.parseHTML(data)).filter('title').text();

            // convert checkboxes to Xbox
            const re = /class=""\stype="checkbox"/g
            if (re.test(data)) {
                data = data.replace(re,'class="Xbox xBox" type="text"');
            }
            // convert radiocheck to Xbox check
            const re2 = /"\stype="checkbox"/g
            if (re2.test(data)) {
                data = data.replace(re2,' Radio" type="text"');
            }

            var $div = $(data);

			var $importedInputForm = $div.find("#inputForm");
			//May-01-2024 Peter Hutten-Czapski
            var ferengi = ($importedInputForm.length === 0);
            if (!ferengi && $importedInputForm.find(".page_container").length === 0) {
                // An #inputForm without this editor's pages is not one of its forms; taking its
                // contents as the canvas would let "Update Eform" overwrite it with whatever they hold.
                custom_alert("We are currently unable to convert eform "+importedName+" as it lacks a recognisable page structure.");
                return false;
            }
            if (ferengi) {
                if ( typeof($div.find("[id^='BGImage']").html() ) == "undefined" ){
                    custom_alert("We are currently unable to convert eform "+importedName+" as it lacks any recognisable background images.");
                    return false;
                }
                if ( typeof($div.find("#page1").html() ) == "undefined"){
                    custom_alert("We are currently unable to convert eform "+importedName+" as it lacks a recognisable page structure.");
                    return false;
                }
            }

			// The default fax number and the tickler option belong to the template: take both from the one
			// being loaded, so that nothing stays behind from the form that was open before. Setting the
			// tick directly leaves the tickler text to the loaded pages, which carry their own.
			defaultFaxNo = $div.find("[name='fax_no']").attr("value") || "";
			$("#defaultFaxNo").val(defaultFaxNo);
			$("#setTickler").prop("checked", /tickler_send_to/.test(data));

            // import the eform name
            eformName = importedName;
            $("#eformNameInput").val(eformName);

            if (window.pdfEditor) window.pdfEditor.reset();
            var $inputForm = $("#inputForm");
            if (ferengi) {
                // loadPages now returns a DocumentFragment — use .append() not .html()
                $inputForm.empty().append(loadPages($div));
            } else {
                // Move child nodes directly to avoid the DOM-text-to-HTML roundtrip (.html() read → .html() write).
                // jQuery .append() moves (not copies) nodes, automatically detaching them from $importedInputForm.
                $inputForm.empty().append($importedInputForm.contents());
            }

            // as checkboxes are now Xboxes the only checkboxes left are in the form controls
            $inputForm.find('[checked]').each(function(){
                $(this).val('X');
                $(this).removeAttr('checked');
            });

			//May-01-2024 Peter Hutten-Czapski
            if (ferengi) {

				// import the default fax number if present
				const regex = /"otherFaxInput"\)\.value="([\d-]*)"/
				if (regex.test(data)) {
					var matches = data.match(regex);
					defaultFaxNo = matches[1];
				}

                $("[id^='BGImage']").addClass("gen-layer1");
				$("[id^='BGImage']").attr( "alt", "background" );
				$("[id^='BGImage']").addClass( "gen-layer1" );

				$("#BottomButtons").remove();
				var pageNo = 1;
				var scaleX = 1;
				var scaleY = 1;
				while ($("#page_"+pageNo).length > 0) {
					var imgWidth = $("#BGImage"+pageNo).css('width');
					if ( imgWidth && imgWidth.length > 3) {
						imgWidth = imgWidth.substring(0, imgWidth.length - 2)*1;
						scaleX = (eFormPageWidthPortrait/imgWidth) * 0.972;// PHC Fudge
						scaleY = scaleX *.995; //PHC Fudge
						console.log("Page "+pageNo+" has scaleX of "+scaleX+" and scaleY of "+scaleY);
					}
					var imgHeight = $("#BGImage"+pageNo).css('height');
					if ( imgHeight && imgHeight.length > 3) {
						imgHeight = imgHeight.substring(0, imgHeight.length - 2)*1;
						//scaleY = eFormPageHeightPortrait/imgHeight;
					}

					ii = $("#BGImage"+pageNo).detach();
					$("#page_"+pageNo).wrapInner("<div class='input_elements'>");
					$("#page_"+pageNo).prepend(ii);
					pageNo++
				}
				$("[id^='BGImage']").prop( "style", "width: auto; height: 100%; z-index: 0;" );
				hh = $(':input[type=hidden]').detach();
				pageNo = pageNo -1;
				bb = readSourceTemplate('eform_bottom_buttons_template');
				$("#page_"+pageNo).parent().append(bb).append(hh); // get the hidden inputs out from the input_elements !important
				var i=1;
				$inputForm.find('input, textarea, #Stamp').not(':input[type=button], :input[type=submit], :input[type=reset], :input[type=hidden], #subject').each(function() {
					$(this).attr("placeholder", $(this).attr("oscarDB"));
					var wrapStyle = $(this).attr("style");
					var wrapClass = "";
					$(this).addClass("gen_input");
					if ($(this).hasClass("Xbox")) {
						$(this).addClass("xBox");
						$(this).removeClass("Xbox");
						wrapClass = "gen-xBox ";
						wrapStyle += " width: 14px; height: 14px;"
					}
					if ($(this).hasClass("Radio")) {
						var names = $(this).attr('class').split(/\s+/);
						j=0
						while (j < names.length) {
							var name = names[j];
							if (name.indexOf('only-one-') === 0) {
								found = name.split('only-one-');
								if (found[1] != "radio"  && found[1] != "") {
									$(this).addClass("only-one-radio#"+found[1]);
									$(this).removeClass(name);
								}
							}
							++j;
						}
						$(this).addClass("cradio");
						$(this).removeClass("Radio");
						$(this).attr("autocomplete", "off");
						setExportedFormHandler(this, 'onclick', 'myupdate(this)');
						var wrap_top = $(this).css("top");
						var wrap_left = $(this).css("left");
						wrapClass = "only-one-radio ";
						wrapStyle = " width: 14px; height: 14px; position: absolute; z-index: 10; top: "+wrap_top+"; left: "+wrap_left+";"

					}
					if ($(this).hasClass("noborder")) {
						$(this).addClass("TextBox noborderPrint");
						$(this).removeClass("noborder");
					}
					if ($(this).is('#Stamp')){
                        $(this).attr("src", getSignatureStampPreviewSrc());
                        $(this).on("error", function() {
                            if (this.src.indexOf("BNK.png") === -1) {
                                this.src = getBlankSignatureStampSrc();
                            }
                        });
						setExportedFormHandler(this, 'onclick', 'toggleMe(this);');
						$(this).attr("alt", "stamp");
						var wrap_width= $(this).attr("width");
						$(this).removeAttr("width");
						$(this).removeAttr("id");
						var wrap_height= $(this).attr("height");
						$(this).removeAttr("height");
						$(this).removeClass();
						$(this).addClass("stamp");
						$(this).attr("style", "width: 100%; height: 100%;");
						var wrap_top = $(this).parent().css("top");
						var wrap_left = $(this).parent().css("left");
						$(this).unwrap();
						wrapClass = "signatureStamp ";
						wrapStyle = "width: "+wrap_width+"px; height: "+wrap_height+"px; position: absolute; z-index: 10; top: "+wrap_top+"; left: "+wrap_left+";"
						$(this).wrap('<div id="gen_widgetIdF'+i+'" class="gen-widget signatureStamp gen-layer3 gen-resize-destroyed gen-draggable-destroyed">');
						$("#signatureDisplay").remove();
					} else {
						$(this).removeAttr("style");
						$(this).wrap('<div id="gen_widgetIdF'+i+'" class="gen-widget '+wrapClass+'gen-layer3 gen-resize-destroyed gen-draggable-destroyed" title="Click to drag. DoubleClick to activate" data-editor-dblclick="mydclick2">');
					}

					$("#gen_widgetIdF"+i).attr("style",wrapStyle);

					// rescale widget locations
					widgetLeft = $("#gen_widgetIdF"+i).css("left").substring(0, $("#gen_widgetIdF"+i).css("left").length - 2);
					$("#gen_widgetIdF"+i).css("left", Math.round(widgetLeft*scaleX)+"px");
					widgetTop = $("#gen_widgetIdF"+i).css("top").substring(0, $("#gen_widgetIdF"+i).css("top").length - 2);
					$("#gen_widgetIdF"+i).css("top", Math.round(widgetTop*scaleY)+"px");

					i++;

				});
				console.log(i + " input elements transformed from a "+pageNo+" page Ferengi eform with scaling of "+scaleX+", "+scaleY);
            }

			//console.log($inputForm.html());
			$('#defaultFaxNo').val(defaultFaxNo);
            // inputForm content was already set above (via DOM node movement for standard forms,
            // or via loadPages for Ferengi forms). The original redundant re-read and re-injection
            // has been removed to prevent an empty-string overwrite after DOM node movement.

            // TODO -- combine with generic makeDraggables and addNewPage
            var $input_elements = $(".input_elements");
			// however check if this is a foreign conversion

            var $pages = $(".page_container");
            $pages.droppable({
                accept: ".gen-layer2, .gen-layer3",
                drop: function(event, ui) {
                    dropOnForm(ui, $(this).find(".input_elements"));
                }
            });
            $("#pagesControlGroup").find(".page_control_item").remove();
            $pages.each(function() { //add the grid to loaded pages
                $("#pagesControlGroup").append(createPageControlDiv($(this)));
                addSnapGuidesTo($(this));
            });
            $pages.find(XBOX_INPUT_SELECTOR).parent().append(createInputOverrideDiv());
            $pages.find(CHEK_INPUT_SELECTOR).parent().append(createInputOverrideDiv());
            $pages.find("select.pdf-choice").parent().append(createInputOverrideDiv());
            $pages.find(TEXT_INPUT_SELECTOR).parent().append(createInputOverrideDiv());
            $pages.find(".signature_data").parent().append(createInputOverrideDiv());
            $pages.find(".signaturePad").each(function() {
                makeSignatureCanvas($(this));
            });

            setNoborderStyle($pages.find(XBOX_INPUT_SELECTOR), xboxBordersVisibleState);
            setNoborderStyle($pages.find(TEXT_INPUT_SELECTOR), textBordersVisibleState);

            undestroy_gen_widgets($input_elements);
            //dragAndDropEnable(false);  //lets have it true May-01-2024

            var pageW = eFormPageWidth;
            var pageH = eFormPageHeight;
            $pages.each(function() {
                pageW = $(this).width();
                pageH = $(this).height();
            });
            $("#gen-setPageWidth").val(pageW);
            $("#gen-setPageHeight").val(pageH);
            //console.info(pageW, pageH);
            var index = 2;
            if (pageW === eFormPageWidthPortrait && pageH === eFormPageHeightPortrait) {
                index = 0;
            } else if (pageW === eFormPageWidthLandscape && pageH === eFormPageHeightLandscape) {
                index = 1;
            }
            setPageOrientation(index);
            return true;
        }

        /**
         * 32-bit FNV-1a over the UTF-16 code units of the text, as eight lower-case hex digits.
         * Must match EFormEditorResolver.fingerprint(...) in Java. It detects change, not tampering.
         */
        function eformFingerprint(text) {
            var hash = 0x811c9dc5;
            for (var i = 0; i < text.length; i++) {
                hash ^= text.charCodeAt(i);
                hash = Math.imul(hash, 0x01000193) >>> 0;
            }
            return ("0000000" + (hash >>> 0).toString(16)).slice(-8);
        }

        function visualEditorMarkerTag(fingerprint) {
            return "<meta name='" + VISUAL_EDITOR_MARKER_NAME + "' content='" + VISUAL_EDITOR_MARKER_CONTENT
                + "' data-fingerprint='" + fingerprint + "'>";
        }

        /**
         * Stamps the marker into generated source, just before its <title>. The fingerprint is taken
         * over the source as it is now, so removing the marker again yields exactly what was hashed.
         */
        function stampVisualEditorMarker(source) {
            var tag = visualEditorMarkerTag(eformFingerprint(source));
            var at = source.indexOf("<title>");
            return (at < 0) ? tag + source : source.slice(0, at) + tag + source.slice(at);
        }

        /**
         * Whether a stored template was saved by this editor and has not been changed anywhere else
         * since: its marker is present and the fingerprint still matches the rest of the markup.
         * Mirrors EFormEditorResolver.resolve(...) == VISUAL, which decides where the eForm Library's
         * Edit action goes; keep the two in step.
         */
        function isVisualEditorAuthored(html) {
            if (!html) {
                return false;
            }
            var match = /<meta name='([a-z-]+)' content='([a-z]+)' data-fingerprint='([0-9a-f]{8})'>/.exec(html);
            if (!match || match[1] !== VISUAL_EDITOR_MARKER_NAME || match[2] !== VISUAL_EDITOR_MARKER_CONTENT) {
                return false;
            }
            var unmarked = html.slice(0, match.index) + html.slice(match.index + match[0].length);
            return eformFingerprint(unmarked) === match[3];
        }

        /**
         * Loads a stored template onto the canvas and, only if it converted, attaches the editor to
         * it so "Update Eform" saves back to the same form (PUT .../{fid}/json) instead of creating a
         * copy. A form this editor did not write is converted: its own scripts are replaced on save,
         * so the reader is told so, and pointed at the HTML source editor that keeps them.
         */
        function loadEformById(id) {
            if (eformSavePending) {
                custom_alert(EFORM_I18N.alertLoadPending);
                return;
            }
            var seq = ++eformLoadSeq;
            eformLoadPending = true;
            $.ajax({
                type: "GET",
                url: OSCAR_EFORM_ENTITY_URL + encodeURIComponent(id),
                dataType: 'json',
                async: true,
                complete: function() {
                    if (seq === eformLoadSeq) {
                        eformLoadPending = false;
                    }
                },
                success: function(data) {
                    if (seq !== eformLoadSeq) {
                        return; // superseded by a later load
                    }
                    if (data.status !== "SUCCESS") {
                        custom_alert(data.error ? data.error.message : EFORM_I18N.alertLoadFailure);
                        return;
                    }
                    var formHtml = data.body.formHtml;
                    var authored = isVisualEditorAuthored(formHtml);
                    var loaded = false;
                    try {
                        loaded = (loadEformData(formHtml) === true);
                    } catch (err) {
                        // The conversion failed part-way, so the canvas may already be partly
                        // replaced. Detach rather than leave it attached to the previous form,
                        // which "Update Eform" would then overwrite with the partial canvas.
                        console.error("Failed to convert eForm:", err);
                        setEformId(0);
                        showEditingBanner(0, false);
                        custom_alert(EFORM_I18N.alertLoadFailure);
                    }
                    if (!loaded) {
                        return;
                    }
                    // The library can rename a template without rewriting its HTML title.
                    eFormBaseName = data.body.formName;
                    if (eFormBaseName) {
                        eformName = eFormBaseName;
                        $("#eformNameInput").val(eformName);
                    }
                    eFormBaseFingerprint = eformFingerprint(formHtml);
                    setEformId(data.body.id);
                    showEditingBanner(data.body.id, !authored);
                    if (!authored) {
                        custom_alert(EFORM_I18N.alertConvertedForm);
                    }
                    console.info("EForm Loaded from Server");
                },
                error: function(jqXHR, textStatus, errorThrown) {
                    if (seq !== eformLoadSeq) {
                        return;
                    }
                    console.error("Failed to load eForm:", textStatus, errorThrown);
                    custom_alert(EFORM_I18N.alertLoadFailure);
                }
            });
        }

        /** Shows which stored form the canvas belongs to, with the way out to its HTML source. */
        function showEditingBanner(id, converted) {
            var asInt = parseInt(id, 10);
            if (!(Number.isInteger(asInt) && asInt > 0)) {
                $("#gen-editingBanner").prop("hidden", true);
                return;
            }
            $("#gen-editingFid").text(asInt);
            $("#gen-editHtmlSourceLink").attr("href", OSCAR_EFORM_HTML_EDITOR_URL + asInt);
            $("#gen-convertedNotice").prop("hidden", !converted);
            $("#gen-editingBanner").prop("hidden", false);
        }

        function init_form_load($element) {

            if (!runStandaloneVersion) {
                $.ajax({
                    // populate the eform list from the server
                    type: "GET",
                    url: OSCAR_EFORM_SEARCH_URL,
                    dataType: 'json',
                    async: true,
                    success: function(data) {

                        var status = data.status;
                        if (status === "SUCCESS") {
                            var options = [""];
                            var values = [0];
                            var selectedId = 0;
                            for (var i = 0; i < data.body.length; i++) {
                                options.push(data.body[i].formName);
                                values.push(data.body[i].id);
                            }

                            var $root = $("<div>", {
                                class: "page_control_item"
                            }).appendTo($element);
                            var $eFormSelect = addSelectMenu($root, "eFormSelect", "Select EForm", options, values);
                            $eFormSelect.selectmenu();
                            var $loadButton = $("<button>", {
                                text: "Load Selected EForm"
                            }).button().click(function(event) {
                                if (selectedId > 0) {
                                    loadEformById(selectedId);
                                }
                                event.preventDefault();
                            }).appendTo($root);

                            $eFormSelect.on("selectmenuchange", (function(event, data) {
                                selectedId = data.item.value;
                            }));
                        }
                    },
                    error: function(jqXHR, textStatus, errorThrown) {
                        console.error("Failed to load eForm list:", textStatus, errorThrown);
                    }
                });
            } else {
                $element.append($("<input>", {
                        type: "file",
                        accept: ".html"
                    })
                    .change(function() {
                        if (this.files && this.files[0]) {
                            var reader = new FileReader();
                            reader.onload = function(e) {
                                $.get(e.target.result, function(data) {
                                    loadEformData(data);
                                    console.info("EForm Loaded from File.");
                                })
                            };
                            reader.readAsDataURL(this.files[0]);
                        }
                    })
                ).append($("<div>").append(
                    $("<label>").text("Note: any custom scripts or styles in the loaded form will not be preserved")
                ));
            }
        }

        function addBackgroundImage($parentElement, srcString) {
            var id = getUniqueId(baseBackImageName);
            var $img = $("<img>", {
				alt: "background",
                id: id,
                class: "gen-layer1"
            }).prependTo($parentElement);
            if (srcString) {
                $img.attr('src', srcString);
            }
            return $img;
        }

        function createPageControlDiv($pageDiv) {

            var $img = $pageDiv.children("img");
            var $root = $("<div>", {
                class: "page_control_item"
            });

            var $fileSelector;

            if (runStandaloneVersion) {
                $fileSelector = $("<input>", {
                    type: "file",
                    accept: ".png"
                }).change(function() {
                    if (this.files && this.files[0]) {
                        var reader = new FileReader();
                        var $fileInput = $(this);
                        reader.onload = function(e) {
                            var src = $fileInput.val().replace(/C:\\fakepath\\/i, '');
                            if (!isValidImageSrc(src)) return;
                            var encodedSrc = encodeURIComponent(src);
                            if ($img == null || $img.length <= 0) {
                                $img = addBackgroundImage($pageDiv, encodedSrc);
                            } else {
                                $img.attr('src', encodedSrc);
                            }
                            $img.on('load', function() {
                                var css;
                                var ratio = $(this).width() / $(this).height();
                                var pratio = (eFormPageWidth / eFormPageHeight);
                                if (ratio < pratio) css = {
                                    width: 'auto',
                                    height: '100%'
                                };
                                else css = {
                                    width: '100%',
                                    height: 'auto'
                                };
                                $(this).css(css);
                            });
                        };
                        reader.readAsDataURL(this.files[0]);
                    }
                });
            }

            var $clearButton = $("<button>", {
                text: "Clear"
            }).button().click(function(event) {
                if ($img != null) {
                    $img.remove();
                    $img = null;
                }
                event.preventDefault();
            });

            var $removePageButton = $("<button>", {
                text: "Remove Page"
            }).button({
                icon: "ui-icon-circle-minus",
                showLabel: false
            }).click(function(event) {
                var $confirm = createConfirmationDialogueElements(CONFIRM_PAGE_REMOVE_TITLE, CONFIRM_PAGE_REMOVE_MESSAGE);
                $confirm.dialog({
                    resizable: false,
                    height: "auto",
                    width: 400,
                    modal: true,
                    buttons: {
                        "Delete": function() {
                            $pageDiv.remove();
                            $root.remove();
                            $(this).dialog("close");
                        },
                        "Cancel": function() {
                            $(this).dialog("close");
                        }
                    },
                    close: function() {
                        $(this).remove();
                    }
                });
                event.preventDefault();
            });

            $root.append($removePageButton).append($clearButton)
            if (!runStandaloneVersion) {

                var options = [""];
                for (var i = 0; i < eFormImageList.length; i++) {
                    options.push(eFormImageList[i]);
                }

                $fileSelector = addSelectMenu($root, "imageSelect", "Select Background Image", options);
                $fileSelector.selectmenu();

                $fileSelector.on("selectmenuchange", (function(event, data) {
                    var selectedFile = $fileSelector.val();
                    if (selectedFile.length < 1) {
                        return;
                    }
                    var src = OSCAR_DISPLAY_IMG_SRC + encodeURIComponent(selectedFile);
                    if ($img == null || $img.length <= 0) {
                        $img = addBackgroundImage($pageDiv, src);
                    } else {
                        $img.attr('src', src);
                    }
                    $img.on('load', function() {
                        var css;
                        var ratio = $(this).width() / $(this).height();
                        var pratio = (eFormPageWidth / eFormPageHeight);
                        if (ratio < pratio) css = {
                            width: 'auto',
                            height: '100%'
                        };
                        else css = {
                            width: '100%',
                            height: 'auto'
                        };
                        $(this).css(css);
                    });

                }));
            } else {
                $root.append($fileSelector);
            }
            return $root;
        }

        function setPageDimensions(newWidth, newHeight) {
            eFormPageWidth = newWidth;
            eFormPageHeight = newHeight;
            $(".page_container").css({
                width: eFormPageWidth,
                height: eFormPageHeight
            });
            $("#eform_container").css({
                'max-width': eFormPageWidth + 'px'
            });

            var $wrapper = $("#eform_view_wrapper");
            var maxWidth = eFormPageWidth + eFormViewPadding;
            //console.info(eFormPageWidth, eFormViewPadding, maxWidth);
            $wrapper.resizable("option", "maxWidth", maxWidth);
            if ($wrapper.width() > maxWidth) {
                $wrapper.width(maxWidth);
            }
        }

        function setEformId(id) {
            var asInt = parseInt(id);
            var $saveBtn = $("#saveToOscarButton")
            if (Number.isInteger(asInt) && asInt > 0) {
                eFormFid = asInt;
                $saveBtn.button('option', 'label', OSCAR_SAVE_MESSAGE_UPDATE);
            } else {
                eFormFid = 0;
                $saveBtn.button('option', 'label', OSCAR_SAVE_MESSAGE_NEW);
            }
        }

        function setPageOrientation(newIndex) {

            var $custWidth = $("#gen-setPageWidth");
            var $custHeight = $("#gen-setPageHeight");
            var $defaultShow = $("#gen-orientationLabel");

            switch (newIndex) {
                case 2: {
                    $custWidth.parent().show();
                    $custHeight.parent().show();
                    $defaultShow.hide();
                    setPageDimensions(parseInt($custWidth.val(), 10), parseInt($custHeight.val()), 10);
                    orientationIndex = 2;
                    break;
                }
                case 1: {
                    $custWidth.parent().hide();
                    $custHeight.parent().hide();
                    $defaultShow.show();
                    setPageDimensions(eFormPageWidthLandscape, eFormPageHeightLandscape);
                    orientationIndex = 1;
                    break;
                }
                default: {
                    $custWidth.parent().hide();
                    $custHeight.parent().hide();
                    $defaultShow.show();
                    setPageDimensions(eFormPageWidthPortrait, eFormPageHeightPortrait);
                    orientationIndex = 0;
                    break;
                }
            }
            $("#gen-orientation").find("input").filter("[value='" + orientationIndex + "']").prop("checked", true).button("refresh");
            $("#gen-orientation").find("input").checkboxradio("refresh");
        }

        function init_setup_controls($element) {

            if (!runStandaloneVersion) {
                $.ajax({
                    type: "GET",
                    url: OSCAR_EFORM_SEARCH_URL + 'images',
                    dataType: 'json',
                    async: false,
                    success: function(data) {
                        var status = data.status;
                        if (status === "SUCCESS") {
                            eFormImageList = data.body;
                        }
                    },
                    error: function(jqXHR, textStatus, errorThrown) {
                        console.error("Failed to load eForm images:", textStatus, errorThrown);
                    }
                });
            }


            var $pagesControlgroup = createFieldset("pagesControlGroup", "Pages");
            var $addPageButtonControlGroup = createFieldset("addPagesControlGroup", null);
            var $addPageButton = $("<button>", {
                text: "Add Page"
            }).button({
                icon: "ui-icon-circle-plus"
                //showLabel: false
            }).click(function(event) {
                var $newPage = createNewPage();
                $pagesControlgroup.append(createPageControlDiv($newPage));
                event.preventDefault();
            });

            var $custDimensionX = $("<div>").append($("<label>", {
                text: "Width:",
                for: "gen-setPageWidth"
            })).append($("<input>", {
                id: "gen-setPageWidth",
                type: "text",
                value: eFormPageWidth
            }));
            var $custDimensionY = $("<div>").append($("<label>", {
                text: "Height:",
                for: "gen-setPageHeight"
            })).append($("<input>", {
                id: "gen-setPageHeight",
                type: "text",
                value: eFormPageHeight
            }));
            var $dimensionInputs = $("<div>", {
                class: "flexH"
            }).append($custDimensionX).append($custDimensionY);

            var labels = ["Portrait", "Landscape", "Custom"];
            var $orinetationRadioGroup = addRadioGroup($element, "gen-orientation", "Orientation", labels);
            $orinetationRadioGroup.on("change", function(e) {
                var value = parseInt($(e.target).val());
                setPageOrientation(value);
            });
            $element.append($dimensionInputs);
            // set inital value index
            setPageOrientation(orientationIndex);

            $element.append($addPageButtonControlGroup.append($addPageButton));
            $addPageButtonControlGroup.append($pagesControlgroup);
            $("<div>").append($("<label>", {
                id: "gen-orientationLabel",
                text: "Page Dimensions: " + eFormPageWidthPortrait + "x" + eFormPageHeightPortrait +
                    " (Landscape: " + eFormPageWidthLandscape + "x" + eFormPageHeightLandscape + ")"
            })).appendTo($dimensionInputs);

            return $pagesControlgroup;
        }

        /** tab 0 setup */

        function initCheckboxTemplateTab($tab) {

            var $options_menu0 = $("<div>", {
                class: "gen-control-menu"
            });
            var $dragFrame0 = createStitchFrame();
            var $checkBoxTemplate = addDraggableInputType($dragFrame0, "checkBoxTemplate", "checkbox", checkboxSize, checkboxSize, ""); //2020-May-02
            //var $x = addDraggableInputType($dragFrame0, "checkBoxTemplate", "hidden", checkboxSize, checkboxSize, ""); //Spacer
            var $rBoxTemplate = addDraggableInputType($dragFrame0, "rBoxTemplate", "text", checkboxSize, checkboxSize, "only-one-radio");
            //var $x = addDraggableInputType($dragFrame0, "checkBoxTemplate", "hidden", checkboxSize, checkboxSize, "");  //Spacer
            var $xBoxTemplate = addDraggableInputType($dragFrame0, "xBoxTemplate", "text", checkboxSize, checkboxSize, "gen-xBox");
            //var $x = addDraggableInputType($dragFrame0, "checkBoxTemplate", "hidden", checkboxSize, checkboxSize, ""); //Spacer
            var $bBoxTemplate = addDraggableInputType($dragFrame0, "bBoxTemplate", "button", checkboxSize, checkboxSize, "all-no-button1");

            $xBoxTemplate.attr("title", "click") // 2020-May-17


            //************************Check box Title Snippet***************************2020-May-14
            var customTitle = $('<input/>')
                .attr('type', "input")
                .attr('name', "boxTitle")
                .attr('id', "boxTitle")
                //.attr('value', "boxTitle")
                .change(function() {
                    newTitle = $('#boxTitle').val()

                    if (newTitle == "") {
                    }
                    $xBoxTemplateInput.attr("title", newTitle);
                    $rBoxTemplateInput.attr("title", newTitle);
                });

            var linkTitle = $('<input/>')
                .attr('type', "input")
                .attr('name', "linkTitle")
                .attr('id', "linkTitle")
                .change(function() {
                    alert("this changed");
                });

            customTitle.css("font-size", "12");
            linkTitle.css("font-size", "12");
            $xBoxTemplate.after(customTitle);
			$xBoxTemplate.before('&nbsp;');
            var $label = $("<label>").text('  Custom Title: ');
            $label.css("fontSize", 12);
            $label.attr('id', "theLabel");
            customTitle.before($label);
            customTitle.after(linkTitle);
            var $label2 = $("<label>").text(' LinkTo:');
            $label2.css("fontSize", 12);
            $label2.attr('id', "theLabel2");
            linkTitle.before($label2);


            //************************ Add classes and functions to boxes ************************
            $xBoxTemplate.attr('data-editor-dblclick', 'mydclick2');
            $xBoxTemplate.attr('title', 'xBox - Click to drag. DoubleClick to activate'); //2020-May-12
            //$textBoxTemplate.attr('title', 'TextBox - Click to drag. DoubleClick to activate');  //2020-May-12
            //$checkBoxTemplate.attr('title', 'Pre-check by Gender');
            $checkBoxTemplate.attr('title', 'Not in use - use pre-check box'); //2020-Sep-23
            $checkBoxTemplate.hide() //2020-Sep-23
            $rBoxTemplate.attr('data-editor-dblclick', 'mydclick');
            
            $rBoxTemplate.attr('title', 'Radio Box - Click to drag. DoubleClick to activate');
            $bBoxTemplate.attr('data-editor-dblclick', 'myextrastep');
            
            $bBoxTemplate.removeClass("gen-widget")
            //$bBoxTemplate.removeClass("cradio")
            $bBoxTemplate.addClass("DoNotPrint")
            $bBoxTemplate.attr('title', 'Click on WHITE FRAME to drag. DoubleClick to activate');
            //$bBoxTemplate.attr('id', 'gen_buttonWidget' )

            //***************************************************************
            var $checkBoxTemplateInput = $checkBoxTemplate.find(":input");
            var $xBoxTemplateInput = $xBoxTemplate.find(":input");
            var $rBoxTemplateInput = $rBoxTemplate.find(":input");
            var $bBoxTemplateInput = $bBoxTemplate.find(":input");
            $xBoxTemplateInput.attr("title", "click") // 2020-May-17
            $checkBoxTemplateInput.addClass("GenderBox") //2020-May-14
            $xBoxTemplateInput.addClass("xBox").attr('autocomplete', 'off');
            $rBoxTemplateInput.addClass("only-one-radio").attr('autocomplete', 'off');
            //$rBoxTemplateInput.addClass("cradio").attr('autocomplete', 'off');
            $rBoxTemplateInput.addClass("cradio");
            setExportedFormHandler($rBoxTemplateInput[0], 'onclick', 'myupdate(this)'); //newwork

            $bBoxTemplateInput.addClass("all-no-button2").attr('value', 'All No');
			setExportedFormHandler($bBoxTemplateInput[0], 'onclick', 'allno();');
            $bBoxTemplateInput.removeClass("gen_input")
			$bBoxTemplate.hide();
            //$bBoxTemplateInput.removeClass("cradio")

            var $checkboxSizeSpinner = createSpinnerElem("checkboxSizeSpinner", "Template Size:", checkboxSize);
            var changeTemplateSize = function(event, ui) {
                checkboxSize = this.value;
                $checkBoxTemplate.css({
                    width: checkboxSize,
                    height: checkboxSize
                });
                $xBoxTemplate.css({
                    width: checkboxSize,
                    height: checkboxSize
                });
                $xBoxTemplate.find(XBOX_INPUT_SELECTOR).css({
                    'font-size': (checkboxSize - 1) + 'px'
                });
                $rBoxTemplate.css({
                    width: checkboxSize,
                    height: checkboxSize
                });
                $rBoxTemplate.find(XBOX_INPUT_SELECTOR).css({
                    'font-size': (checkboxSize - 1) + 'px'
                });
                $bBoxTemplate.css({
                    width: checkboxSize,
                    height: checkboxSize
                });
                $bBoxTemplate.find(XBOX_INPUT_SELECTOR).css({
                    'font-size': (checkboxSize - 1) + 'px'
                });
            };
            $checkboxSizeSpinner.find(":input").spinner({
                min: checkboxSizeRange[0],
                max: checkboxSizeRange[1],
                stop: changeTemplateSize,
                spin: changeTemplateSize
            });
            var $checkByGenderChkbox = $("<input>", {
                id: "gen-precheckByGender",
                type: "checkbox",
                checked: false
            });
            var $allNoChkbox = $("<input>", {
                id: "gen-all-no",
                type: "checkbox",
                checked: false,
				change: function(event, ui) {
					$bBoxTemplate.toggle();
					// PHC TODO
				}
            });
            var $preCheckCheckbox = $("<input>", {
                id: "gen-precheckCheckboxId",
                type: "checkbox",
                checked: false,
                change: function(event, ui) {
                    var $xbox = $xBoxTemplate.find(":input");
                    //var $chkbox = $checkBoxTemplate.find(":input");
					var $rbox = $rBoxTemplate.find(":input");
                    $xbox.val($xbox.val() === 'X' ? '' : 'X');
					$rbox.val($rbox.val() === 'X' ? '' : 'X');
                    //$chkbox.prop('checked', !($chkbox.is(':checked')));
                    if ($(this).is(':checked') && $checkByGenderChkbox.is(':checked')) {
                        $checkByGenderChkbox.prop('checked', false);
                        $checkByGenderChkbox.change();
                    }
                }
            });
            $tab.append($options_menu0);
            $tab.append($dragFrame0);
            $options_menu0.append($checkboxSizeSpinner);
            $options_menu0.append($("<div>").append($("<label>", {
                text: "Pre-Check:",
                for: "gen-precheckCheckboxId"
            })).append($preCheckCheckbox));
            $options_menu0.append($("<div>").append($("<label>", {
                for: "gen-all-no",
                text: "All No function"
            })).append($allNoChkbox));
            $options_menu0.append($("<div>").append($("<label>", {
                for: "gen-precheckByGender",
                text: "Pre-Check by Gender"
            })).append($checkByGenderChkbox));
            var $div01 = $("<div>").appendTo($options_menu0);
            var $gender_select = addSelectMenu($div01, "genderSelect0", "Check When", ["M", "F", "T", "O", "U"]);
            $gender_select.selectmenu("disable");
            var removeGenderPrecheckClasses = function(index, curclass) {
                return (curclass.match(/(^|\s)gender_precheck_\S+/g) || []).join(' ');
            };
            $gender_select.on("selectmenuchange", (function(event, data) {
                $checkBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
				$rBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
                $xBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
            }));
            $checkByGenderChkbox.on('change', function() {
                if ($(this).is(':checked')) {
                    $gender_select.selectmenu("enable");
                    $checkBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
					$rBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
                    $xBoxTemplateInput.removeClass(removeGenderPrecheckClasses).addClass("gender_precheck_" + $gender_select.val());
                    if ($preCheckCheckbox.is(':checked')) {
                        $preCheckCheckbox.prop('checked', false);
                        $preCheckCheckbox.change();
                    }
                } else {
                    $gender_select.selectmenu("disable");
                    $checkBoxTemplateInput.removeClass(removeGenderPrecheckClasses);
					$rBoxTemplateInput.removeClass(removeGenderPrecheckClasses);
                    $xBoxTemplateInput.removeClass(removeGenderPrecheckClasses);
                }
            });


            //************************************add function to checkbox****************************** //2020-May-02
            var $oscarCheckbox2 = $('<input>', {
                id: 'toggleCheckbox2',
                type: 'checkbox'
            });
            var $oscarCheckbox2label = $('<label>', {
                text: 'Add function',
                for: 'toggleCheckbox2'
            });

            var $oscarCheckbox22 = $('<input>', { // 2020-May-19
                id: 'toggleCheckbox22',
                type: 'checkbox'
            });
            var $oscarCheckbox22label = $('<label>', {
                text: 'Add SideBar',
                for: 'toggleCheckbox22'
            });

            $preCheckCheckbox.after($oscarCheckbox2)
            $('#toggleCheckbox2').before($oscarCheckbox2label)

            $preCheckCheckbox.after($oscarCheckbox22) // 2020-May-19  2020-Sep-23
            $('#toggleCheckbox22').before($oscarCheckbox22label)

            $oscarCheckbox22.on('change', function(event, ui) {
                if ($oscarCheckbox22.is(':checked')) {
                    setSideBar = "on"
                } else {
                    setSideBar = ""
                }

            })


            $( function() {
                var dialog, form,

                event_name = $( "#event_name" ),
                parameters = $( "#parameters" ),
                allFields = $( [] ).add( event_name ).add( parameters ),
                tips = $( ".validateTips" );

                function attachFunction() {
		            allFields.removeClass( "ui-state-error" );
		            etrigger=event_name.val();
		            parameter=parameters.val();
                    if ($('#typeFlag').text()=='Checkbox'){
                        $('#xBoxTemplate').find(':input').attr(etrigger, parameter);
                        $('#rBoxTemplate').find(':input').attr(etrigger, parameter);
                    } else {
                        $('#textBoxTemplate').find(':input').attr(etrigger, parameter);
                        $('#textAreaTemplate').find(':input').attr(etrigger, parameter);
                    }
                    dialog.dialog( "close" );
		            return
                }

                dialog = $( "#dialog-form" ).dialog({
                  autoOpen: false,
                  height: "auto",
                  width: 600,
                  modal: true,
                  buttons: {
                    "Attach Function": attachFunction,
                    "Close": function() {
                      if ($('#typeFlag').text()=='Checkbox'){
                        $('#xBoxTemplate').find(':input').css('background-color', 'aquamarine');
                        $('#rBoxTemplate').find(':input').each(function() { setExportedFormHandler(this, 'onclick', 'myupdate(this)'); });
                        $('#rBoxTemplate').find(':input').css('background-color', 'pink');
                      } else {
                        $('#textBoxTemplate').find(':input').removeAttr('style');
                        $('#textAreaTemplate').find(':input').attr('style', 'resize: none');
                      }
                      dialog.dialog( "close" );
                    }
                  },
                  close: function() {
                    form[ 0 ].reset();
                    allFields.removeClass( "ui-state-error" );
                  }
                });

                form = dialog.find( "form" ).on( "submit", function( event ) {
                  event.preventDefault();
                  attachFunction();
                });

                $( "#create-fcn" ).button().on( "click", function() {
                  dialog.dialog( "open" );
                });
              } );

            $oscarCheckbox2.on('change', function(event, ui) {
                var x; // placeholder for the string for the event attribute
                var y; //placeholder for the string for the parameterized function
                if ($oscarCheckbox2.is(':checked')) {
                    listfc(); //create select list of functions
                    var e = document.getElementById('mySelect');
                    $(e).css('background-color', 'yellow')
                    $(e).focus();
                    $(e).attr('size', e.length + 1);
                    e.onclick = function() {
                        var strUser = e.options[e.selectedIndex].text;
                        var strContent = e.options[e.selectedIndex].value;

                        //****For CheckBox******************************
                        $( "#daFcn" ).text(strContent);
                        $( "#typeFlag" ).text("Checkbox");
                        switch (strUser) {
                            case "LinkTextBoxfunction":
                                $('#event_name').val('onblur').change();
                                $( "#parameters" ).val(strUser + '(this)');
                                break;

                            case "LinkXBoxfunction": // if{} below
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val('myupdate(this); LinkXBoxfunction(this)');
                                break;

                            case "fixSin":
                                //      /(\d)(?=(\d\d\d)+(?!\d))/g, '$1-')       for SIN number
                                //      /(\d{3})(\d{3})(\d{4})/, '($1) $2-$3'   for Phone number
                                var myRe = "/(\\d)(?=(\\d\\d\\d)+(?!\\d))/g,'$1-'"; //2020-Mar-23
                                zz = myRe.split(",")
                                $('#event_name').val('onblur').change();
                                $( "#parameters" ).val(strUser + '(this,' + zz[0] + ',' + zz[1] + ')');
                                break;

                            default:
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val(strUser + '(this)');

                        }
                        $( "#dialog-form" ).dialog( "open" );

                        //**********************************
                        $xBoxTemplate.find(':input').css('background-color', 'lime'); // 2020-May-17
                        $rBoxTemplate.find(':input').css('background-color', 'red');


                        if (strUser == "LinkXBoxfunction") {
                            $rBoxTemplate.find(':input').each(function() {
                                setExportedFormHandler(this, 'onclick', 'myupdate(this);LinkXBoxfunction(this)');
                                setExportedFormHandler(this, 'onmouseover', 'LinkXBoxfunctionMouseover(this)');
                                setExportedFormHandler(this, 'onmouseout', 'LinkXBoxfunctionMouseout(this)');
                            });
                            $xBoxTemplate.find(':input').each(function() {
                                setExportedFormHandler(this, 'onclick', 'myupdate(this);LinkXBoxfunction(this)');
                                setExportedFormHandler(this, 'onmouseover', 'LinkXBoxfunctionMouseover(this)');
                                setExportedFormHandler(this, 'onmouseout', 'LinkXBoxfunctionMouseout(this)');
                            });
                        }

                        $('#mySelect').remove() //close select list
                        closeNavGen() //close side bar
                    }

                } else {
                    $('#mySelect').remove(); //close select list
                    closeNavGen(); //close side bar
                    $xBoxTemplate.find(':input').css('background-color', 'aquamarine');
                    $('#rBoxTemplate').find(':input').each(function() { setExportedFormHandler(this, 'onclick', 'myupdate(this)'); }); //2020-May-27
                    $rBoxTemplate.find(':input').css('background-color', 'pink');
                    if (x != null) {
                        $xBoxTemplate.find(':input').removeAttr(x);
                        $rBoxTemplate.find(':input').removeAttr(x);
                    }
                }

            })

        }


        /** tab 1 setup */

        function initTextboxTemplateTab($tab) {
            var $options_menu1 = $("<div>", {
                class: "gen-control-menu"
            });

            var $dragFrame11 = createStitchFrame().attr('id', 'dragframe11');
            var $dragFrame12 = createStitchFrame().attr('id', 'dragframe12');
            var $textBoxTemplate = addDraggableInputType($dragFrame11, "textBoxTemplate", "text", textBoxWidth, textBoxHeight, "");
            var $textAreaTemplate = addDraggableInputType($dragFrame12, "textAreaTemplate", "textarea", textBoxWidth, textBoxHeight, "");
            var $textSizeSpinnerW = createSpinnerElem("textSizeSpinnerW", "Template Width:", textBoxWidth);
            var onTextSizeSpinnerW = function(event, ui) {
                textBoxWidth = this.value;
                $textBoxTemplate.css({
                    width: textBoxWidth
                });
                $textAreaTemplate.css({
                    width: textBoxWidth
                });
            };
            var onTextSizeSpinnerH = function(event, ui) {
                textBoxHeight = this.value;
                $textBoxTemplate.css({
                    height: textBoxHeight
                });
                $textAreaTemplate.css({
                    height: textBoxHeight
                });
            };
            $textSizeSpinnerW.find(":input").spinner({
                min: textBoxSizeRange[0],
                max: textBoxSizeRange[1],
                stop: onTextSizeSpinnerW,
                spin: onTextSizeSpinnerW
            });
            var $textSizeSpinnerH = createSpinnerElem("textSizeSpinnerH", "Template Height:", textBoxHeight);
            $textSizeSpinnerH.find(":input").spinner({
                min: textBoxSizeRange[0],
                max: textBoxSizeRange[1],
                stop: onTextSizeSpinnerH,
                spin: onTextSizeSpinnerH
            });

            $tab.append($options_menu1);
            $tab.append($("<label>", {
                for: $dragFrame11.attr('id'),
                text: "Single Line Input"
            })).append($dragFrame11);
            $tab.append($("<label>", {
                for: $dragFrame12.attr('id'),
                text: "Multi Line Input"
            })).append($dragFrame12);

            $options_menu1.append($textSizeSpinnerW)
                .append($textSizeSpinnerH)
                .append($("<div>").append($("<label>", {
                    text: "Prefilled Text:",
                    for: "gen-textBoxDefaultTextId"
                })).append($("<input>", {
                    id: "gen-textBoxDefaultTextId",
                    type: "text",
                    value: "",
                    change: function(event, ui) {
                        $textBoxTemplate.find(":input").val($(this).val());
                        $textBoxTemplate.find(":input").attr("title", $(this).val());
                        $textAreaTemplate.find("textarea").text($(this).val());
                    }
                }))).append($("<div>").append($("<label>", {
                    text: "Placeholder:",
                    for: "gen-textBoxPlaceholderId"
                })).append($("<input>", {
                    id: "gen-textBoxPlaceholderId",
                    type: "text",
                    value: "",
                    change: function(event, ui) {
                        $textBoxTemplate.find(":input").attr('placeholder', ($(this).val()));
                        $textAreaTemplate.find("textarea").attr('placeholder', ($(this).val()));
                    }
                })));

            /* set up oscar database tag selection */
            var $oscarDbCheckbox = $("<input>", {
                id: "toggleGOscarDbCheckbox",
                type: "checkbox",
                name: "radio1"
            });

            //************************************
            var $oscarDbCheckbox2 = $('<input>', {
                id: 'toggleGOscarDbCheckbox2',
                type: 'checkbox'
            });
            var $oscarDbCheckbox3 = $('<input>', {
                id: 'toggleGOscarDbCheckbox3',
                type: 'checkbox'
            });
            var $oscarDbCheckbox4 = $('<input>', {
                id: 'toggleGOscarDbCheckbox4',
                type: 'checkbox'
            });
            //********************************
            var y = '<label for="toggleGOscarDbCheckbox5">Measurements:</label><input id="toggleGOscarDbCheckbox5" name = "radio1" type="checkbox">' +
                ' Push to Chart<input id="toggleGOscarDbCheckbox10" data-on-click="visualEditor.measureTag" type="checkbox">'
            $('<div>').append($('<label>', {
                text: 'Use Database Tag:',
                for: 'toggleGOscarDbCheckbox'
            })).append($oscarDbCheckbox).appendTo($options_menu1).append(y)
            //***********************************

            var y = '<label for="toggleGOscarDbCheckbox7">Value</label><input id="toggleGOscarDbCheckbox7" data-on-click="visualEditor.measureTag" name="radio2" type="radio" checked>'
            var z = '<label for="toggleGOscarDbCheckbox8">Date Observed</label><input id="toggleGOscarDbCheckbox8" data-on-click="visualEditor.measureTag" name="radio2" type="radio">'
            var q = '<label for="toggleGOscarDbCheckbox9">Comment</label><input id="toggleGOscarDbCheckbox9" data-on-click="visualEditor.measureTag" name="radio2" type="radio">'
            $('<div>').append($('<label>', {
                text: 'Add function:',
                for: 'toggleGOscarDbCheckbox2'
            })).append($oscarDbCheckbox2).appendTo($options_menu1).append(y);
            $('<div>').append($('<label>', {
                text: 'Make DatePicker:',
                for: 'toggleGOscarDbCheckbox3'
            })).append($oscarDbCheckbox3).appendTo($options_menu1).append(z);
            //*********************************
            var $div1 = $('<div>').appendTo($options_menu1);
            var $db_tag_select = addSelectMenu($div1, 'oscarDbTagSelect', 'Select Tag:', getOscarDBTags());
            $db_tag_select.selectmenu('disable');
            $db_tag_select.on('selectmenuchange', (function(event, data) {

                $textBoxTemplate.find(':input').attr('oscarDB', $db_tag_select.val());
                $('#someName').val($db_tag_select.val()); //2020-May-01
                $textAreaTemplate.find('textarea').attr('oscarDB', $db_tag_select.val());
				$textBoxTemplate.find(':input').attr('placeholder', $db_tag_select.val()); //2024-May-01
				$textAreaTemplate.find('textarea').attr('placeholder', $db_tag_select.val()); //2024-May-01
                $textBoxTemplate.find(':input').attr('title', $db_tag_select.val()); //2019-Feb-14
                $textAreaTemplate.find('textarea').attr('title', $db_tag_select.val()); //2019-Feb-14

            }));
            $('#oscarDbTagSelect-button').hide() //???????????



            //****************Text Box Title Snippet *************************************
            function titleSnippet() {
                //$textBoxTemplate.css('background-color', 'yellow')  //2020-May-01
                $textBoxTemplate.attr('title', 'TextBox - Click to drag. DoubleClick to activate'); // 2020-May-13
                $textAreaTemplate.attr('title', 'TextBox - Click to drag. DoubleClick to activate'); // 2020-May-17

                
                $textBoxTemplate.attr('data-editor-dblclick', 'mydclick2'); // 2020-May-14
                $textAreaTemplate.attr('data-editor-dblclick', 'mydclick2'); // 2020-May-17 now
                var customTitle = $('<input/>')
                    .attr('type', "input")
                    .attr('name', "someName")
                    .attr('id', "someName")
                    .attr('value', ""); // 2020-May-03
                customTitle.css("font-size", "12");
                $textBoxTemplate.after(customTitle);
                //$('#someName').val($db_tag_select.val());

                var $label = $("<label>").text('  Custom Title: ');
                $label.css("fontSize", 12);
                $label.attr('id', "theLabel");

                customTitle.before($label);

                document.getElementById("someName").style.width = textBoxWidth;
                document.getElementById("someName").style.height = textBoxHeight;

                $("#someName").change(function() {
                    $textBoxTemplate.find(':input').attr('title', $('#someName').val());
                    $textAreaTemplate.find(':input').attr('title', $('#someName').val());
                });


                $("#someName").focus(function() {
                    $textBoxTemplate.find(':input').attr('title', $('#someName').val());
                    $textAreaTemplate.find(':input').attr('title', $('#someName').val()); // 2020-May-12
                });


                $textBoxTemplate.find(':input').attr('title', ""); // 2020-May-03
                $textAreaTemplate.find('textarea').attr('title', ""); //2020-May-03
                $textBoxTemplate.find(':input').addClass('TextBox') //2020-May-14
                $textAreaTemplate.find('textarea').addClass('TextArea') //2020-May-14
            }

            //************************************************
            titleSnippet() //2020-May-03

            $oscarDbCheckbox.on('change', function(event, ui) { //2020-May-15

                if ($(this).is(':checked')) {

                    dbWindow($db_tag_select) //open db tag window  //2021-May-06

                    $textBoxTemplate.find(':input').val("")
                    $textBoxTemplate.find(':input').removeAttr('oscarDB');
                    $('#toggleGOscarDbCheckbox5').prop('checked', false);
                    $('#toggleGOscarDbCheckbox10').prop('checked', false);
                    $('#MeasureSelect').hide()
                    $('#oscarDbTagSelect-button').show()
                    $db_tag_select.selectmenu('enable');
                    $('#oscarDbTagSelect-button').prop('disabled', false);

                    $('#someName').val($db_tag_select.val()); // PHC TO DO
                    $textBoxTemplate.find(":input").attr('placeholder', $db_tag_select.val());
                    $textAreaTemplate.find("textarea").attr('placeholder', $db_tag_select.val());
                    $('#someName').trigger("change"); //  2020-May-12

                    //**************************************************************************************
                    $textBoxTemplate.find(':input').attr('oscarDB', $db_tag_select.val());
                    $textAreaTemplate.find('textarea').attr('oscarDB', $db_tag_select.val());
                } else {

                    $('#someName').val(""); // 2020-May-03

                    $db_tag_select.selectmenu('disable');
                    $textBoxTemplate.find(':input').removeAttr('oscarDB');
                    $textAreaTemplate.find('textarea').removeAttr('oscarDB');
                    $textBoxTemplate.find(':input').removeAttr('title');
                    $textAreaTemplate.find('textarea').removeAttr('title');
                    $textBoxTemplate.find(':input').removeAttr('placeholder'); //2024-May-01
                    $textAreaTemplate.find('textarea').removeAttr('placeholder'); //2024-May-01
                    $('#oscarDbTagSelect-button').hide()

                }
            });

            //**************************************
            var x; // placeholder for the string for the event attribute
            var y; //placeholder for the string for the parameterized function
            $oscarDbCheckbox2.on('change', function(event, ui) {
                if ($(this).is(':checked')) {

                    listfc() //create select list of functions
                    var e = document.getElementById('mySelect');
                    $(e).css('background-color', 'yellow')
                    $(e).focus() //alert(e.length)
                    $(e).attr('size', e.length + 1);
                    e.onclick = function() {
                        var strUser = e.options[e.selectedIndex].text;
                        var strContent = e.options[e.selectedIndex].value;

                        //****For Textbox******************************
                        $textBoxTemplate.find(':input').removeClass('mydateclass');
                        $( "#daFcn" ).text(strContent);
                        $( "#typeFlag" ).text("Text box");
                        switch (strUser) {
                            case "LinkTextBoxfunction":
                                $('#event_name').val('onblur').change();
                                $( "#parameters" ).val(strUser + '(this)');
                                break;

                            case "LinkXBoxfunction": // if{} below
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val('myupdate(this); LinkXBoxfunction(this)');
                                break;

                            case "fixSin":
                                //      /(\d)(?=(\d\d\d)+(?!\d))/g, '$1-')       for SIN number
                                //      /(\d{3})(\d{3})(\d{4})/, '($1) $2-$3'   for Phone number
                                var myRe = "/(\\d)(?=(\\d\\d\\d)+(?!\\d))/g,'$1-'"; //2020-Mar-23
                                zz = myRe.split(",")
                                $('#event_name').val('onblur').change();
                                $( "#parameters" ).val(strUser + '(this,' + zz[0] + ',' + zz[1] + ')');
                                break;

                            case "dateReformat":
                                var zz = "'yyyy-mmm-dd'";
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val(strUser + '(this,' + zz + ')');
                                $textBoxTemplate.find(':input').addClass('mydateclass');
                                break;

                            case "removeLineFeeds":
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val(strUser + '(this)');
                                $textAreaTemplate.find(':input').attr('title', 'Double-click to compress, shift-click to reset');
                                break;

                            case "makehyperlink":
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val(strUser + '(this)');
                                $textBoxTemplate.find(':input').attr('style', 'color:blue;');
                                document.getElementById('gen-textBoxDefaultTextId').value = 'http://';
                                alert("http://www.cnn.com  -  for webpage link \nmailto:joe@cnn.com  -  for email link \nThe value of this field can be edited later for pretty printing; the html link data is retained in the field title");
                                break;

                            default:
                                $('#event_name').val('onclick').change();
                                $( "#parameters" ).val(strUser + '(this)');

                        }
                        $( "#dialog-form" ).dialog( "open" );
                        $(e).remove() //close select list
                        closeNavGen() //close side bar

                    };
                } else {
                    //alert("unchecked")
                    var e = document.getElementById('mySelect');
                    document.getElementById('gen-textBoxDefaultTextId').value = ''
                    $(e).remove() //close select list
                    closeNavGen() //close side bar

                    $textBoxTemplate.find(':input').removeAttr('style');
                    $textBoxTemplate.find(':input').removeClass('mydateclass')
                }
            });
            $oscarDbCheckbox3.on('change', function(event, ui) {
                if ($(this).is(':checked')) {
                    $textBoxTemplate.find(":input").addClass("hasDatepicker");
                } else {
                    $textBoxTemplate.find(":input").removeClass("hasDatepicker");
                }
            });
            //**************************

            $('#toggleGOscarDbCheckbox5').on('change', function(event, ui) { //??????
                if ($(this).is(':checked')) {

                    $('#toggleGOscarDbCheckbox').prop('checked', false); //2020-May-01
                    $db_tag_select.selectmenu('disable');
                    $textBoxTemplate.find(':input').removeAttr('oscarDB');
                    $textAreaTemplate.find('textarea').removeAttr('oscarDB');
					$textBoxTemplate.find(':input').removeAttr('placeholder'); //2024-May-01
					$textAreaTemplate.find('textarea').removeAttr('placeholder'); //2024-May-01 invalid pseudo
                    //$('#someName').remove();  //2020-May-01
                    //$('#theLabel').remove();  //2020-May-01
                    $('#someName').val(""); // 2020-May-03

                    measureArray = measureArray.sort()
                    var myDiv = document.getElementById('oscarDbTagSelect-button'); //Append option list to page
                    var selectList2 = document.createElement('select');
                    selectList2.id = 'MeasureSelect';
                    $(myDiv).after(selectList2);

                    var e = document.getElementById("MeasureSelect");

                    $(e).change(function() {
                        var y = $(this);

                        measureTagfx(y)
                    });
                    //Create and append the options
                    for (var i = 0; i < measureArray.length; i++) {
                        var option = document.createElement('option');
                        // option.value = measureArray[i];
                        // option.title = measureArray[i];
                        option.text = measureArray[i]
                        selectList2.appendChild(option);
                        $('#oscarDbTagSelect-button').hide() //working here
                    }

                    measureTagfx()

                } else {
                    $('#MeasureSelect').hide()
                    $('#oscarDbTagSelect-button').show()
                    measureTagfx(y)
                    $('#oscarDbTagSelect-button').hide() //working here
                    $textBoxTemplate.find(':input').val("")
                    $textBoxTemplate.find(':input').removeAttr('oscarDB');
                    $textBoxTemplate.find(':input').removeAttr('title'); //2019-Feb-15
                    //$textAreaTemplate.find('textarea').removeAttr('title'); //2019-Feb-15
                    $('#toggleGOscarDbCheckbox10').prop('checked', false);
                }
            });
            //*************************
            $oscarDbCheckbox4.on('change', function(event, ui) {
                if ($(this).is(':checked')) {
                    measureArray = measureArray.sort()
                    var myDiv = document.getElementById('oscarDbTagSelect-button'); //Append option list to page
                    var selectList2 = document.createElement('select');
                    selectList2.id = 'MeasureSelect';
                    $(myDiv).after(selectList2);
                    //Create and append the options
                    for (var i = 0; i < measureArray.length; i++) {
                        var option = document.createElement('option');
                        // option.value = measureArray[i];
                        // option.title = measureArray[i];
                        option.text = measureArray[i]
                        selectList2.appendChild(option);
                    }
                } else {
                    $('#MeasureSelect').hide()
                }
            });

            //***************************************
        }
        /** tab 2 setup */
        function initLabelTemplateTab($tab) {
            var $options_menu2 = $("<div>", {
                class: "gen-control-menu"
            });
            var $dragFrame21 = createStitchFrame();
            var $labelTemplate = addDraggableLabel($dragFrame21, "textlabelTemplate", "sample text", "label-style_1");

            $tab.append($options_menu2);
            $tab.append($dragFrame21);

            $options_menu2.append($("<label>", {
                text: "Label Text:",
                for: "gen-textLabelValueId"
            })).append($("<input>", {
                id: "gen-textLabelValueId",
                type: "text",
                value: "sample text",
                change: function(event, ui) {
                    $labelTemplate.text($(this).val());
                }
            }));
        }
        /** tab 3 setup */
        function initShapeTemplateTab($tab) {
            var $dragFrame31 = createStitchFrame();
            addDraggableShape($dragFrame31, "square", defaultShapeSize, defaultShapeSize, "square");
            addDraggableShape($dragFrame31, "square-rounded", defaultShapeSize, defaultShapeSize, "square-rounded");
            addDraggableShape($dragFrame31, "circle", defaultShapeSize, defaultShapeSize, "circle");
            $tab.append($dragFrame31);
        }
        /** tab 4 setup */
        function initImageTemplateTab($tab) {

            var $dragFrame41 = createStitchFrame();

            if (!runStandaloneVersion) {
                var options = [""];
                for (var i = 0; i < eFormImageList.length; i++) {
                    options.push(eFormImageList[i]);
                }

                var $widget = null;

                var $fileSelector = addSelectMenu($tab, "imageSelect2", "Select Image", options);
                $fileSelector.selectmenu();
                $tab.append($dragFrame41);

                $fileSelector.on("selectmenuchange", (function(event, data) {
                    var selectedFile = $fileSelector.val();
                    if (selectedFile.length < 1) {
                        return;
                    }
                    var src = OSCAR_DISPLAY_IMG_SRC + encodeURIComponent(selectedFile);

                    // remove the old widget
                    if ($widget) {
                        $widget.remove();
                    }
                    // create a fake element to load the image (need to get the attributes height/width)
                    var $img = $("<img>", {
                        src: src,
                        hidden: "hidden"
                    }).appendTo($dragFrame41);

                    $img.on('load', function() {
                        $widget = addDraggableImage($dragFrame41, getUniqueId(baseImageWidgetName), $(this).width(), $(this).height(), src, "");
                        $img.remove(); //remove the fake, not needed now
                    });

                }));
            } else {

                $tab.append($("<span>", {
                    text: "Images must be in same folder as the generator ",
                    css: {
                        flex: 1
                    }
                }));

                var $fileSelector2 = $("<input>", {
                    type: "file",
                    accept: ".png"
                }).change(function() {
                    if (this.files && this.files[0]) {
                        var reader = new FileReader();
                        var $fileInput = $(this);
                        reader.onload = function(readerEvt) {
                            var img = new Image();
                            img.src = readerEvt.target.result;
                            var src = $fileInput.val().replace(/C:\\fakepath\\/i, '');
                            img.onload = function() {
                                console.log(img.width, img.height);
                                addDraggableImage($dragFrame41, getUniqueId(baseImageWidgetName), img.width, img.height, src, "");
                            }
                        };
                        reader.readAsDataURL(this.files[0]);

                    }
                }).appendTo($tab);
            }
			$tab.append($dragFrame41);
        }
        /** signature tab init */  //reworked May 01 2024
        function initSignatureTemplateTab($tab) {


            var $dragFrame51 = createStitchFrame();
            var src = getSignatureStampPreviewSrc();
            addDraggableStamp($dragFrame51, "signatureStamp", 255, 50, src, "signatureStamp");
            $tab.append($dragFrame51);
            var $label = $("<label>").text('  Add Signature Stamp: ');
            $label.css("fontSize", 12);
            $label.attr('id', "stampLabel");
            $dragFrame51.before($label);

            if (!signaturePadLoaded) {
                $tab.append($("<span>", {
                    text: "Missing External Signature Source Code File for Wet Signatures",
                    style: 'font-size:9px'
                }));

            } else {
                var $dragFrame52 = createStitchFrame();
                addDraggableSignaturePad($dragFrame52, "signaturePad", 255, 50, "signaturePad");
                $tab.append($dragFrame52);
                $label = $("<label>").text('  Add Wet Signature: ');
                $label.css("fontSize", 12);
                $label.attr('id', "padLabel");
                $dragFrame52.before($label);
            }
        }

        function init_input_controls($element) {

            var tabNames = [EFORM_I18N.tabCheckbox, EFORM_I18N.tabTextBox, EFORM_I18N.tabLabel, EFORM_I18N.tabShapes, EFORM_I18N.tabImages, EFORM_I18N.tabSignature];
            var $tabs = addTabs($element, "control_menu_1-placement-tabs", tabNames);
            /* tab 0 -- Checkbox */
            initCheckboxTemplateTab($tabs[0]);
            /* tab 1 -- Text Box */
            initTextboxTemplateTab($tabs[1]);
            /* tab 2 -- Labels */
            initLabelTemplateTab($tabs[2]);
            /* tab 3 -- Shapes */
            initShapeTemplateTab($tabs[3]);
            /* tab 4 -- Images */
            initImageTemplateTab($tabs[4]);
            /* tab 5 -- Signaure Pad */
            initSignatureTemplateTab($tabs[5]);

            for (var i = 0; i < $tabs.length; i++) {
                $tabs[i].addClass("flexV");
            }

            /* input common footer */
            var $footer = createFieldset("form-building-controls", "Controls")
                .append($("<div>")).append($("<label>", {
                    text: EFORM_I18N.helpAltResize
                }))
                .append($("<div>")).append($("<label>", {
                    text: EFORM_I18N.helpShiftAspectRatio
                }))
                .append($("<div>")).append($("<label>", {
                    text: EFORM_I18N.helpCtrlCVCopy
                }));
            var $control_fieldset = createFieldset("grid-guide_options", "Guide Options");
            var $trash_box = createTrashFrame();
            $trash_box.append("<span class='ui-icon ui-icon-trash' style='-webkit-transform: scale(2);'></span> Trash");
            $trash_box.droppable({
                accept: ".ui-draggable",
                hoverClass: "gen-trashHover",
                drop: function(event, ui) {
                    var ele = $(ui.draggable);
                    if (!ele.hasClass("gen-cloneable")) {
                        ui.draggable.remove();
                    }
                }
            });
            //$trash_box.appendTo($rootElement);
            var $guideRulerEnabled = $("<div>")
                .append($("<label>", {
                    text: EFORM_I18N.labelShowRulerMarks,
                    for: "toggleRuler"
                }))
                .append($("<input>", {
                    id: "toggleRuler",
                    type: "checkbox",
                    checked: defaultShowRuler,
                    css: {
                        width: "16px",
                        height: "16px"
                    }
                }).change(function() {
                    $(".gen-snapGuide").find(".handle").toggleClass("ruler", $(this).is(':checked'));
                }));
            $(".gen-snapGuide").find(".handle").toggleClass("ruler", defaultShowRuler); //initialize
            var $guideToggleCheckbox = $("<div>")
                .append($("<label>", {
                    text: EFORM_I18N.labelEnableSnapGuides,
                    for: "toggleSnapGuides"
                }))
                .append($("<input>", {
                    id: "toggleSnapGuides",
                    type: "checkbox",
                    checked: defaultEnableSnapGuides,
                    css: {
                        width: "16px",
                        height: "16px"
                    }
                }).change(function() {
                    $(".gen-snapGuide").toggle($(this).is(':checked'));
                }));
            $control_fieldset.append($guideToggleCheckbox).append($guideRulerEnabled);

            var $hbox = $("<div>").append($trash_box).append($control_fieldset).append($footer);
            $element.append($hbox);
        }

        function setNoborderStyle($selector, value) {
            // sets radiobox border to Always Visible
            var x = $selector.attr('class')
            if (x) {
                var n = x.indexOf('cradio');
                if (n > 0) {
                    value = 3
                }
            }

            if ($selector == null) return false;
            switch (value) {
                case 2:
                    $selector.toggleClass("noborder", true).toggleClass("noborderPrint", false);
                    break;
                case 1:
                    $selector.toggleClass("noborder", false).toggleClass("noborderPrint", true);
                    break;
                case 3: // always visible
                    $selector.toggleClass("noborder", false).toggleClass("noborderPrint", false);
                    break;
                default: // always visible
                    $selector.toggleClass("noborder", false).toggleClass("noborderPrint", false); //2022-May-30
                    break;
            }
        }

        function init_style_controls($element) {

            var visibilityLables = ["Always Visible", "Invisible on Print", "Always Invisible"];
            var $textHideOptions = addRadioGroup($element, "gen-text-border-radio", "Text Borders", visibilityLables);
            $textHideOptions.on("change", function(e) {
                var value = parseInt($(e.target).val());
                var $selector = $(".input_elements").find(TEXT_INPUT_SELECTOR);
                textBordersVisibleState = value;
                setNoborderStyle($selector, value);
            });
            // set inital value index
            $textHideOptions.find("input").filter("[value='" + textBordersVisibleState + "']").prop("checked", true).button("refresh");

            var $xboxHideOptions = addRadioGroup($element, "gen-xbox-border-radio", "xBox Borders", visibilityLables);
            $xboxHideOptions.on("change", function(e) {
                var value = parseInt($(e.target).val());
                var $selector = $(".input_elements").find(XBOX_INPUT_SELECTOR);
                xboxBordersVisibleState = value;
                setNoborderStyle($selector, value);
            });
            // set inital value index
            $xboxHideOptions.find("input").filter("[value='" + xboxBordersVisibleState + "']").prop("checked", true).button("refresh");

        }

        function init_finalize_controls($element) {
            var $options_menu = $("<div>", {
                class: "gen-control-menu"
            });
            var $toggleFaxControls = $("<input>", {
                id: "toggleFaxControls",
                type: "checkbox",
                css: {
                    width: "16px",
                    height: "16px"
                },
                checked: defaultIncludeFaxControl
            })
            var $toggleTickler = $("<input>", {
                id: "setTickler",
                type: "checkbox",
                css: {
                    width: "16px",
                    height: "16px"
                },
				click: function(event) {
                        // AddEFormController creates the tickler from the named fields of the submitted form, so the
                        // weeks box needs its name, and the sentence must follow the tick like those fields do.
                        $("#tickle_dialog").remove();
                        if (this.checked) {
                            $("#BottomButtons").prepend("<div id='tickle_dialog'>This form will set a tickler for the MRP when submitted, faxed or saved as a PDF in <input type='number' id='tickler_weeks' name='tickler_weeks' size='3' min='0' max='520' required='required' value='5' /> weeks </div>");
                        }
                    }
            })

            $options_menu.append($("<div>").append($("<label>", {
                text: "Eform Name",
                for: "eformNameInput"
            })).append($("<input>", {
                id: "eformNameInput",
                type: "text",
                value: eformName,
				css: {
                    width: "160px",
                    height: "16px"
                },
                change: function(event, ui) {
                    eformName = $(this).val();
                }
            })));
            $options_menu.append($("<div>").append($("<label>", {
                text: "Include Fax Controls",
                for: "toggleFaxControls"
            })).append($toggleFaxControls));

            $options_menu.append($("<div>").append($("<label>", {
                text: "Default Fax No",
                for: "defaultFaxNo"
            })).append($("<input>", {
                id: "defaultFaxNo",
                type: "text",
				css: {
                    width: "160px",
                    height: "16px"
                },
                title: "555-555-5555",
                change: function(event, ui) {
                    defaultFaxNo = $(this).val();
                }
            })));
            $options_menu.append($("<div>").append($("<label>", {
                text: "Include Set Tickler",
                for: "setTickler"
            })).append($toggleTickler));

            $options_menu.append($("<div>").append($("<label>", {
                text: "Stand alone testing",
                for: "standAlone"
            })).append($("<input>", {
                id: "standAlone",
                type: "checkbox"
            })));

            $element.append($options_menu);

            $element.append($('<button>', {
                    id: "showSource",
                    text: EFORM_I18N.buttonViewSource,
                    click: function(event) {
                        showSource($toggleFaxControls.is(':checked'));
                        event.preventDefault();
                    }
                }).button({
                    icon: "ui-icon-newwin"
                }))
                .append($('<button>', {
                    id: "downloadSource",
                    text: EFORM_I18N.buttonDownload,
                    click: function(event) {
                        downloadSource($toggleFaxControls.is(':checked'));
                        event.preventDefault();
                    }
                }).button({
                    icon: "ui-icon-document"
                }))
                .append($('<button>', {
                    id: "printPreview",
                    text: EFORM_I18N.buttonPrintPreview,
                    click: function(event) {
                        onEformPrint();
                        event.preventDefault();
                    }
                }).button({
                    icon: "ui-icon-print"
                }));

            // button for saving directly to oscar eforms
            if (!runStandaloneVersion) {
                $element.append($('<button>', {
                    id: "saveToOscarButton",
                    text: OSCAR_SAVE_MESSAGE_NEW,
                    click: function(event) {
                        saveToOscarEforms($toggleFaxControls.is(':checked'));
                        event.preventDefault();
                    }
                }).button({
                    icon: "ui-icon-disk"
                }));
            }
        }

        function addSnapGuidesTo($element) {
            var $vertSnapBox = $("<div>", {
                class: "gen-snapGuide",
                height: "100%"
            }).append($("<div>", {
                class: "gen-snapLine vertical"
            }).append($("<p>", {
                class: "handle" //ruler
            }).disableSelection())).appendTo($element);
            var $horzSnapBox = $("<div>", {
                class: "gen-snapGuide",
                width: "100%"
            }).append($("<div>", {
                class: "gen-snapLine horizontal"
            }).append($("<p>", {
                class: "handle" //ruler
            }).disableSelection())).appendTo($element);
            $vertSnapBox.draggable({
                containment: $element,
                handle: "p"
            });
            $horzSnapBox.draggable({
                containment: $element,
                handle: "p"
            });
            $vertSnapBox.toggle(defaultEnableSnapGuides);
            $horzSnapBox.toggle(defaultEnableSnapGuides);
        }
        /** create and return html for a new eform page */
        function createNewPageDiv() {
            return $("<div>", {
                id: getUniqueId(basePageName),
                class: "page_container",
                css: {
                    width: eFormPageWidth,
                    height: eFormPageHeight
                }
            }).append($("<div>", {
                class: "input_elements"
            }));
        }
        /** add a new page to the eform */
        function createNewPage() {
            var $newpage = createNewPageDiv();
            //TODO better way of appending pages to the form (that won't rely on BottomButtons placement)
            $newpage.insertBefore($("#BottomButtons"));

            $newpage.droppable({
                accept: ".gen-layer2, .gen-layer3",
                drop: function(event, ui) {
                    dropOnForm(ui, $(this).find(".input_elements"));
                }
            });
            addSnapGuidesTo($newpage);
            return $newpage;
        }

        function dragAndDropEnable(enable) {
            if (enable) {
                $('.gen-draggable').draggable("enable");
                $('.inputOverride').attr("disabled", false);
            } else {
                $('.gen-draggable').draggable("disable");
                $('.inputOverride').attr("disabled", true);
                //make xBoxes work in generator (have to unbind and rebind click events)
                var $input_elements = $(".input_elements");
                $input_elements.find(".xBox").unbind("click");
                initXBoxes($input_elements);
            }
            dragAndDropEnabled = enable;
        }

        function onKeyUp(e) {

            if (!e.altKey) {
                $('.gen-resizable').resizable("disable");
            }
            if (!e.shiftKey) {
                enableElementHighlights = false;
            }
        }

        function onKeyDown(e) {
            if (e.altKey) {
                $('.gen-resizable').resizable("enable");
                e.preventDefault();
            }
            if (e.shiftKey && !e.altKey) {
                enableElementHighlights = true;
            }

            if (e.ctrlKey && e.which == 67) { //Ctrl C
                var $widget;
                if ($mouseTargetElement.hasClass("gen-widget")) {
                    $widget = $mouseTargetElement;
                } else {
                    $widget = $mouseTargetElement.parent(".gen-widget");
                }
                if ($globalSelectedElement) {
                    $globalSelectedElement.removeClass("selectedHighlight");
                }
                if ($widget.length > 0) {
                    $globalSelectedElement = $widget;
                    $globalSelectedElement.addClass("selectedHighlight");
                } else {
                    $globalSelectedElement = null;
                }
            } else if (dragAndDropEnabled && $globalSelectedElement && $mouseTargetElement && e.ctrlKey && e.which == 86) { //Ctrl V
                // paste an element to the closest input_elements div to mouse target
                var $appendTo;
                if ($mouseTargetElement.hasClass("input_elements")) {
                    $appendTo = $mouseTargetElement;
                } else {
                    $appendTo = $mouseTargetElement.parents(".input_elements");
                }
                if ($appendTo.length > 0) {
                    var relativeXPosition =  Math.round((currentMousePos.x - $appendTo.offset().left)); //2024-May-01
                    var relativeYPosition = Math.round((currentMousePos.y - $appendTo.offset().top)); //2024-May-01
                    var pos = {
                        top: relativeYPosition,
                        left: relativeXPosition,
                        position: "absolute"
                    };

                    var $clone = cloneWidgetAt($appendTo, pos, $globalSelectedElement);
                    $clone.removeClass("selectedHighlight");
                }
            }
            if ($mouseTargetElement && e.which == 46) { //DEL key
                var $toDelete;
                if ($mouseTargetElement.hasClass("gen-widget")) {
                    $toDelete = $mouseTargetElement;
                } else if ($mouseTargetElement.parents(".gen-widget").length > 0) {
                    $toDelete = $mouseTargetElement.parents(".gen-widget");
                }
                if ($toDelete) {
                    if ($globalSelectedElement && ($toDelete.is($globalSelectedElement) ||
                            $.contains($toDelete.get(0), $globalSelectedElement.get(0)))) {
                        $globalSelectedElement.removeClass("selectedHighlight");
                        $globalSelectedElement = null;
                    }
                    $toDelete.remove();
                    $mouseTargetElement = null;
                }
            }
        }

        function onContainerMouseMove(e) {

            var elem = e.target || null;
            if ($mouseTargetElement != null) {
                $mouseTargetElement.removeClass("divHighlight");
            }
            if (elem != null) {
                $mouseTargetElement = $(elem);
                if (enableElementHighlights) {
                    $mouseTargetElement.addClass("divHighlight");
                }
            }
        }

        function init() {
            /* browser check */
            if (!(inFirefox || inChrome)) {
                $("#main_container").html("This page only works when loaded in Mozilla Firefox or Google Chrome.");
                return false;
            }
            signaturePadLoaded = (typeof SignaturePad !== 'undefined');
            console.info("signature loaded: " + signaturePadLoaded);

            /* set up element positioning */
            var $eform_container = $("#eform_container");
            $("#eform_view_wrapper").resizable({
                handles: "e",
                minWidth: eFormViewMinWidth,
                maxWidth: eFormPageWidthLandscape + 25
            });

            var $page1 = createNewPage();
            //add_background_image($image_frame);
            init_form_load($('#control_menu_1-load'));
            var $pageControl = init_setup_controls($('#control_menu_1-page_setup'));
            $pageControl.append(createPageControlDiv($page1));
            init_input_controls($('#control_menu_1-placement'));
            init_style_controls($('#control_menu_1-stylize'));
            init_finalize_controls($('#control_menu_1-finalize'));
            //init_control_info_bar($('#control'), $eform_container);

            $("#control_menu_1").accordion({
                heightStyle: "content",
                collapsible: true,
                active: defaultMenuOpenIndex,
                activate: function(event, ui) {
                    dragAndDropEnable(ui.newPanel.hasClass("gen-allow_drag"));
                }
            });

            $(document).keydown(onKeyDown);
            $(document).keyup(onKeyUp);

            /* In the generator we don't want to print/submit like a normal e-form
             * so we override the functions here to disable/change their actions within the e-form generator! */
            onEformSubmit = function() {
                custom_alert('This would submit the eform');
                return false;
            };
            onEformPrint = function() {
                write_values_to_html();
                var divToPrint = document.getElementById('eform_container');
                var style1 = document.getElementById('eform_style').innerHTML;
                var style2 = document.getElementById('eform_style_shapes').innerHTML;
                var style3 = document.getElementById('eform_style_signature').innerHTML;
                // Build the print HTML without inline onload (blob URLs inherit strict scriptPolicy CSP).
                var htmlPrint = '<html><head><title>' + escapeHtmlText(eformName) + '</title><style>' + style1 + style2 + style3 +
                    '</style></head><body>' + divToPrint.innerHTML + '</body></html>';
                // Use a Blob URL instead of document.write to avoid DOM text reinterpreted as HTML
                var blob = new Blob([htmlPrint], {type: 'text/html;charset=UTF-8'});
                var url = URL.createObjectURL(blob);
                // Revoke after BLOB_URL_REVOKE_TIMEOUT_MS as a safety fallback (handles popup-blocked case too)
                var revokeTimer = setTimeout(function() { URL.revokeObjectURL(url); }, BLOB_URL_REVOKE_TIMEOUT_MS);
                var newWin = window.open(url, 'Print-Window');
                if (newWin) {
                    newWin.addEventListener('load', function() {
                        clearTimeout(revokeTimer);
                        URL.revokeObjectURL(url);
                        try {
                            newWin.focus();
                            newWin.print();
                            setTimeout(function() {
                                try { newWin.close(); } catch (closeErr) {}
                            }, 1000);
                        } finally {
                            newWin.opener = null;
                        }
                    });
                } else {
                    // Popup was blocked — revoke immediately
                    clearTimeout(revokeTimer);
                    URL.revokeObjectURL(url);
                }
            };
            onEformPrintSubmit = function() {
                onEformPrint();
                custom_alert('This would submit the eform');
                return false;
            };
            $eform_container.mousemove(onContainerMouseMove);
            $(document).mousemove(function(event) {
                currentMousePos.x = event.pageX;
                currentMousePos.y = event.pageY;
            });

            // Opened from the eForm Library's Edit action: pre-load that form (#3166).
            if (INITIAL_EFORM_FID > 0) {
                loadEformById(INITIAL_EFORM_FID);
            }
        }

        /** Explicit host adapter passed to library/eforms/pdf/editor.js so the PDF module has no implicit globals. */
        function buildPdfEditorHost() {
            return {
                getFid: function() { return eFormFid; },
                isBusy: function() { return eformLoadPending || eformSavePending; },
                getBusyAlert: function() { return EFORM_I18N.alertLoadPending; },
                getDisplayImageSrc: function() { return OSCAR_DISPLAY_IMG_SRC; },
                getPageDate: function() {
                    var el = document.getElementById("pdfTools");
                    var stamp = el && el.dataset ? el.dataset.pageDate : "";
                    return /^\d{8}$/.test(stamp) ? stamp : new Date().toISOString().slice(0, 10).replace(/-/g, "");
                },
                isDragEnabled: function() { return dragAndDropEnabled; },
                isXboxBordersVisible: function() { return xboxBordersVisibleState; },
                isTextBordersVisible: function() { return textBordersVisibleState; },
                nextWidgetId: function() { return getUniqueId(baseWidgetName); },
                nextInputId: function() { return getUniqueId(baseInputName); },
                createNewPage: function() { return createNewPage(); },
                addBackgroundImage: function(page, url) { return addBackgroundImage(page, url); },
                createPageControlDiv: function(page) { return createPageControlDiv(page); },
                createBasicDraggableDiv: function(id, w, h, cls) { return createBasicDraggableDiv(id, w, h, cls); },
                createInputOverrideDiv: function() { return createInputOverrideDiv(); },
                cloneSignaturePad: function(parent, style) { return cloneWidgetAt(parent, style, $("#signaturePad")); },
                makeDraggable: function(widget) { makeDraggable(widget, false, ".gen-layer1, .gen-layer2, .gen-layer3"); },
                makeResizable: function(widget) { makeResizable(widget); },
                setDragEnabled: function(enabled) { dragAndDropEnable(enabled); },
                setNoborderStyle: function(input, visible) { setNoborderStyle($(input), visible); },
                wrap: function(el) { return $(el); },
                firstPageControl: function() { return $("#pagesControlGroup .page_control_item").first(); },
                pagesControlGroup: function() { return $("#pagesControlGroup"); },
                registerSavedImage: function(name) { eFormImageList.push(name); },
                alert: function(msg) { custom_alert(msg); }
            };
        }


        /**
         * Validates image src URLs using an allowlist to prevent XSS via dangerous URI schemes.
         */
        function isValidImageSrc(url) {
            if (!url || typeof url !== 'string') return false;
            if (/^(\/(?!\/)|\.\/|\.\.\/)/.test(url)) return true;
            if (/^https?:\/\//i.test(url)) return true;
            if (/^data:image\//i.test(url)) return true;
            if (/^[\w][\w.\- ]*$/.test(url)) return true;
            console.error('isValidImageSrc: rejected URL:', url.substring(0, 50));
            return false;
        }

        function getBlankSignatureStampSrc(){
            return runStandaloneVersion ? "BNK.png" : OSCAR_DISPLAY_IMG_SRC + "BNK.png";
        }

        function getSignatureStampPreviewSrc(){
            return runStandaloneVersion ? getBlankSignatureStampSrc() : OSCAR_PROVIDER_SIGNATURE_IMG_SRC;
        }

        function initXBoxes() {
            var $selector = $(".input_elements");
            $selector.find(".xBox").click(function() {
                $(this).val($(this).val() === 'X' ? '' : 'X');
                $(this).css("background", "white");
            }).keypress(function(event) {
                if (event.which != 0) {
                    $(this).click();
                    return false;
                }
            });
        }

        var needToConfirm = false;

        function setDirtyFlag() {
            needToConfirm = true;
        }

        function releaseDirtyFlag() {
            needToConfirm = false;
        }

        function confirmExit(event) {
            if (needToConfirm) {
                var msg = (EFORM_I18N && EFORM_I18N.confirmUnsavedChanges)
                    ? EFORM_I18N.confirmUnsavedChanges
                    : "You have attempted to leave this page. If you have made any changes to the fields without clicking the Save button, your changes will be lost. Are you sure you want to exit this page?";
                if (event) {
                    event.preventDefault();
                    event.returnValue = msg;
                }
                return msg;
            }
        }

       function SELECT_FUNCTION() {} //Start function list here and below

       function copyToEncounter(myelement) {
            text = myelement.value
	          try {
		        if( window.parent.opener.document.forms["caseManagementEntryForm"] != undefined ) {
			        window.parent.opener.pasteToEncounterNote(text);
		          }else if( window.parent.opener.document.encForm != undefined ){
			        window.parent.opener.document.encForm.enTextarea.value = window.parent.opener.document.encForm.enTextarea.value + text;
		          }else if( window.parent.opener.document.getElementById(noteEditor) != undefined ){
			        window.parent.opener.document.getElementById(noteEditor).value = window.parent.opener.document.getElementById(noteEditor).value + text;
		          }else if(window.parent.opener.parent.opener.document.forms["caseManagementEntryForm"] != undefined){
			          window.parent.opener.parent.opener.pasteToEncounterNote(text);
		          }else if( window.parent.opener.parent.opener.document.encForm != undefined ){
			        window.parent.opener.parent.opener.document.encForm.enTextarea.value = window.parent.opener.parent.opener.document.encForm.enTextarea.value + text;
		          }else if( window.parent.opener.parent.opener.document.getElementById(noteEditor) != undefined ){
			        window.parent.opener.parent.opener.document.getElementById(noteEditor).value = window.parent.opener.parent.opener.document.getElementById(noteEditor).value + text;
			        }
	        } catch(e) {
		        alert(text + " could not be copied to the encounter note.");
	        }
       }

       function maketime(myelement){  //2020-Oct-07
           var dt=new Date();
           //var time=dt.getHours() + ':' + (dt.getMinutes()<10?'0':'') + dt.getMinutes()
           var time= (dt.getHours()<10?'0':'') + dt.getHours() + ':' + (dt.getMinutes()<10?'0':'') + dt.getMinutes()
           myelement.value=time
           }

        function myerror(myelement) { //not used for now. Rather use reImg()
            //function to load image as standalone
            var newsrc = myelement.src.split('%7D')[1]
            myelement.src = newsrc
        }

        function makehyperlink(myelement) {  //2021-Apr-01
            document.getElementById(myelement.id).readOnly = true;
            document.getElementById(myelement.id).style.color = "blue";
            window.open(myelement.value)
        }

        function removeLineFeeds(myelement) {
            var str = myelement.value.replace(/(\r\n\t|\n|\r\t)/gm, '; ');
            document.getElementById(myelement.id).value = str;
            document.getElementById(myelement.id).style.fontSize = '12px';
            $(document).click(function(e) {
                if (e.shiftKey) {
                    document.getElementById(myelement.id).style.fontSize = '14px';
                }
            });
        }

        function dateReformat(mydate, drfString) {
            // yyyy-mmm-dd
            var f_Str = new Array(5)
            for (i = 0; i < 5; i++) {
                f_Str[i] = ""
            }

            var count = 0
            for (i = 0; i < drfString.length; i++) {

                var x = drfString.charCodeAt(i)
                var nextx = drfString.charCodeAt(i + 1)

                var letter = x > 64 && x < 123
                var nextletter = nextx > 64 && nextx < 123

                switch (true) {
                    case letter:
                        f_Str[count] = f_Str[count] + drfString[i]
                        if (nextletter == false) {
                            count = count + 1
                        }
                        break;


                    case !letter:
                        f_Str[count] = f_Str[count] + drfString[i]
                        if (nextletter == true) {
                            count = count + 1
                        }
                        break;


                    default:
                        alert("Neither")

                }

            }

            //Today's date
            var month = new Array(11);
            month[0] = "Jan";
            month[1] = "Feb";
            month[2] = "Mar";
            month[3] = "Apr";
            month[4] = "May";
            month[5] = "Jun";
            month[6] = "Jul";
            month[7] = "Aug";
            month[8] = "Sep";
            month[9] = "Oct";
            month[10] = "Nov";
            month[11] = "Dec";

            var today = new Date(mydate.value);
            today.setTime(today.getTime() + (today.getTimezoneOffset() * 60 * 1000))
            if (isNaN(today)) {
                return false
            }
            var dd = today.getDate();
            var mm = today.getMonth() + 1; //January is 0!
            var mmm = month[today.getMonth()]
            var yy = today.getFullYear().toString().substr(-2);
            var yyyy = today.getFullYear();


            if (dd < 10) {
                dd = '0' + dd
            }
            if (mm < 10) {
                mm = '0' + mm
            }
            var dateParts = { dd: dd, mm: mm, mmm: mmm, yy: yy, yyyy: yyyy };
            var today = (dateParts[f_Str[0]] !== undefined ? dateParts[f_Str[0]] : '')
                + f_Str[1]
                + (dateParts[f_Str[2]] !== undefined ? dateParts[f_Str[2]] : '')
                + f_Str[3]
                + (dateParts[f_Str[4]] !== undefined ? dateParts[f_Str[4]] : '');
            document.getElementById(mydate.id).value = today;

            return today
        }


        //---Start Float Box
        function openNav() {
            window.resizeTo(1100, 900)
            document.getElementById("mySidenavGen2").style.width = "250px";
        }

        function closeNav() {
            document.getElementById('mySidenavGen2').style.width = '0';
        }

        function updateReq(myelement, mytype) {
            //alert(myelement)
            if (myelement == 'Clear All') {
                for (i = 48; i < 51; i++) {
                    g = '#gen_inputId' + i
                    //alert(g)
                    $(g).val('')
                }
            }

            for (i = 48; i < 51; i++) {
                g = '#gen_inputId' + i
                t = '#gen_inputId' + mytype
                //alert(t)
                if ($(g).val() == '' && myelement != 'Clear All') {
                    $(g).val(myelement)
                    $(t).click()
                    return
                }
            }
        }
        //---END Float Box


        function fixSin(elem, myexp, myexp2) {
            var e = document.getElementById(elem.id).value
            //alert(e)
            if (e.indexOf('-') > -1 || e.indexOf(' ') > -1) {
                //alert(e)
                return
            }
            //**convert string of numbers to 999-999-999 format
            //myRe = "/(\\d)(?=(\\d\\d\\d)+(?!\\d))/g, '$1-'"
            var myRe = new RegExp(myexp)
            var myRe2 = myexp2
            //var newsin = e.replace(/(\d)(?=(\d\d\d)+(?!\d))/g, '$1-');
            var newsin = e.replace(myRe, myRe2);
            document.getElementById(elem.id).value = newsin
        }

        function SaveHTML(eformname) {
            var blob = new Blob([$("html").html()], {
                type: "text/html;charset=utf-8"
            });
            saveAs(blob, eformname); //saveAs() defined in FileSaver.js
        }

        function LinkXBoxfunction(e,msg) {
            var res = "LinkedTo-" + e.id + "-"
            var x = '[title*="' + res + '"]'
            var valAll = document.querySelectorAll(x)

            for (i = 0; i < valAll.length; i++) {
                $(valAll[i]).css('background-color', '')
                if(msg){
                $(valAll[i]).val(msg)
                }
                if (e.value != "X") {
                    var valAll = document.querySelectorAll(x)
                    $(valAll[i]).css('background-color', 'lightyellow')
                    $(valAll[i]).val("")
                }
            }
        }

        function LinkTextBoxfunction(e) {
            var y = e.title.split("-")
            document.getElementById(y[1]).title = e.value
            document.getElementById(y[1]).value = "X"
            if(!e.value){
            document.getElementById(y[1]).value = ""
            }
        }

        function stretchy(e) {
            var width = e.parentNode.offsetWidth
            e.onfocus = function() {
                e.parentNode.style.width = (e.value.length + 10) * 8;
            };
            e.onkeyup = function() {
                e.parentNode.style.width = (e.value.length + 10) * 8;
            };
            e.onblur = function() {
                e.parentNode.style.width = width;
                LinkTextBoxfunction(e)
            };
        }

        function copyField(e) {
            e.select();
            document.execCommand('copy');
            $(e).css('background-color', 'pink');
        }

        function copyToSubject(myelement) {
            text = myelement.value;
            $('#subject').val($('#subject').val()+text+" ");
        }

        function textToSubject(text) {
            $('#subject').val($('#subject').val()+text+" ");
        }


    function bindEditorDelegatedEvents() {
        document.addEventListener('dblclick', function (event) {
            var target = event.target && event.target.closest
                ? event.target.closest('[data-editor-dblclick]')
                : null;
            if (!target) {
                return;
            }
            var action = target.dataset.editorDblclick;
            if (action === 'mydclick2') {
                mydclick2(target);
            } else if (action === 'mydclick') {
                mydclick(target);
            } else if (action === 'myextrastep') {
                myextrastep(target);
            }
        });
        document.addEventListener('keyup', setDirtyFlag);
        window.addEventListener('beforeunload', confirmExit);
    }

    carlosPage.on('click', {
        'visualEditor.submit': function () { onEformSubmit(); },
        'visualEditor.print': function () { onEformPrint(); },
        'visualEditor.printSubmit': function () { onEformPrintSubmit(); },
        'visualEditor.measureTag': function (control) { measureTagfx(control); }
    });

    carlosPage.start('eform.visualEditor', function (root) {
        if (root && root.dataset && root.dataset.settings) {
            EDITOR_SETTINGS = JSON.parse(root.dataset.settings);
            EFORM_I18N = EDITOR_SETTINGS.i18n || {};
            INITIAL_EFORM_FID = Number(EDITOR_SETTINGS.initialFid || 0);
        }
        populateAttachableFunctions();
        enableEditorButtons();
        expandEditorWindow();
        bindEditorDelegatedEvents();
        if (!runStandaloneVersion) {
            init();
        }
    });

    // Expose explicit host adapter for library/eforms/pdf/boot.js.
    window.buildPdfEditorHost = buildPdfEditorHost;

/* Suppress the leave-page confirmation dialog when a logout broadcast signal is received.
 * logout.jsp broadcasts 'logout' on the 'carlos_logout' BroadcastChannel and sets
 * the 'carlos_logout_signal' localStorage key. Either signal releases the dirty flag
 * so the beforeunload handler does not prompt the user, then closes this popup window. */
(function() {
    var logoutChannel = null;
    function handleLogoutSignal() {
        releaseDirtyFlag();
        if (logoutChannel) { try { logoutChannel.close(); } catch(e) {} logoutChannel = null; }
        try { window.close(); } catch(e) {}
    }
    try {
        logoutChannel = new BroadcastChannel('carlos_logout');
        logoutChannel.onmessage = function(e) {
            if (e.data === 'logout') { handleLogoutSignal(); }
        };
    } catch(e) {}
    window.addEventListener('storage', function(e) {
        if (e.key === 'carlos_logout_signal' && e.newValue !== null) { handleLogoutSignal(); }
    });
    window.addEventListener('beforeunload', function() {
        if (logoutChannel) { try { logoutChannel.close(); } catch(e) {} logoutChannel = null; }
    });
}());

}());
