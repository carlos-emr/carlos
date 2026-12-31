<%--

    Copyright (c) 2012- Centre de Medecine Integree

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
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    The documents that have come in and are not filed yet: one queue and folder, one document in the frame, and the
    form that files it. IncomingDocumentsController fills the attribute "incoming" (IncomingDocumentsViewModel).
--%>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Document" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="fast" value="${incoming.entryMode() eq 'Fast'}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<html lang="${pageContext.request.locale.language}">
<head>
<style>
    .autocomplete_style {
        background: #fff;
        text-align: left;
        z-index: 2;
    }

    .autocomplete_style ul {
        border: 1px solid #aaa;
        margin: 0px;
        padding: 2px;
        list-style: none;
    }

    .autocomplete_style ul li.selected {
        background-color: #ffa;
        text-decoration: underline;
    }

    /* Save & Next stays unmistakably grey until a patient is selected; Bootstrap's
       default disabled state keeps the primary blue and reads as clickable.
       pointer-events must come back on: Bootstrap's .btn:disabled removes hit testing,
       which would silently kill both the tooltip and the not-allowed cursor. The
       disabled attribute still prevents activation, so the button stays unclickable. */
    #save:disabled {
        background-color: #adb5bd;
        border-color: #adb5bd;
        color: #495057;
        opacity: 1;
        cursor: not-allowed;
        pointer-events: auto;
    }

    /* Constrain the left panel so fields don't extend off-page */
    #incoming-docs-wrapper > table { width: 100%; table-layout: fixed; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child { width: 380px; overflow: hidden; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child table { width: 100% !important; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child input[type="text"],
    #incoming-docs-wrapper > table > tbody > tr > td:first-child select {
        max-width: 100%;
        box-sizing: border-box;
    }
    #incoming-docs-wrapper fieldset { border: 1px solid #ddd; border-radius: 4px; padding: 8px; margin-bottom: 8px; }
    #incoming-docs-wrapper legend { font-size: 12px; font-weight: bold; padding: 0 4px; width: auto; float: none; }
    #incoming-docs-wrapper fieldset input[type="button"] {
        font-size: 11px; padding: 2px 6px; margin: 1px;
    }


    .multiPage {
        background-color: #dc3545;
        color: #ffffff;
        font-weight: 600;
        padding: 0.15rem 0.45rem;
        border-radius: 0.25rem;
        font-size: 0.85em;
    }

    .topalign {
        vertical-align: text-top;
    }

    #incoming-docs-wrapper {
        margin: auto 15px;
    }

    * table {
        border-collapse: collapse;
        width: 100%;
    }
</style>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <link href="${carlos:forHtmlAttribute(ctx)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/share/css/global.css"/>
    <link href="${carlos:forHtmlAttribute(ctx)}/css/fontawesome-all.min.css" rel="stylesheet">
    <!-- main calendar program -->
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.js"></script>
    <!-- language for the calendar -->
    <script type="text/javascript"
            src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>
    <!-- the following script defines the Calendar.setup helper function, which makes
           adding a calendar a matter of 1 or 2 lines of code. -->
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar-setup.js"></script>
    <!-- calendar stylesheet -->
    <link rel="stylesheet" type="text/css" media="all" href="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.css" title="win2k-cold-1"/>
    <script language="javascript" type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>
    <!-- Prototype.js/effects.js/controls.js removed — using vanilla JS (Phase 1c migration) -->

    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.css"/>

    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/demographicProviderAutocomplete.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/carlosAutocomplete.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/documentDescriptionTypeahead.js"></script>

    <link rel="stylesheet" type="text/css" media="all" href="${carlos:forHtmlAttribute(ctx)}/share/css/demographicProviderAutocomplete.css"/>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/css/autocomplete.css"/>
    <script type="text/javascript">
        var curPage = ${incoming.page()};
        var totalPage = ${incoming.pages()};
        var ctx = '${carlos:forHtmlAttribute(ctx)}';

        function popupPage(vheight, vwidth, varpage) {
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=0,top=0,left=0";
            var popup = window.open(page, "PopUp", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        function loadSelectedPdf(pdfDir) {
            seldocobj = document.getElementById('SelectPdfList');
            pdfNo = seldocobj.selectedIndex;
            if (pdfNo > 0) {
                loadPdf(pdfNo, pdfDir);
            } else {
                alert("<fmt:message key="dms.incomingDocs.nothingSelected"/>");
            }

        }

        function loadSelectedPage(queueId, pdfDir, pdfName) {
            seldocobj = document.getElementById('SelectPageList');
            PageNo = seldocobj.selectedIndex;

            if (PageNo > 0) {
                curPage = PageNo;
                showPageImg(queueId, pdfDir, pdfName, curPage);
            } else {
                alert("<fmt:message key="dms.incomingDocs.nothingSelected"/>");
            }
        }

        function loadPdf(pdfNo, pdfDir) {
            if (parseInt(pdfNo, 10) <= 0) {
                pdfNo = "1";
            }
            document.PdfInfoForm.pdfName.value = "";
            document.PdfInfoForm.pdfNo.value = pdfNo;
            document.PdfInfoForm.pdfDir.value = pdfDir;
            document.PdfInfoForm.submit();
        }

        /** What is chosen in one of the three lists holds for this window and is kept for the next ones. */
        function choose(field, list) {
            var chosen = document.PdfInfoForm[field];
            chosen.value = document.getElementById(list).value;
            chosen.disabled = false;
            document.PdfInfoForm.submit();
        }

        function setImageType() {
            document.PdfInfoForm.pdfPageNumber.value = curPage;
            choose('defaultImageType', 'imageTypeList');
        }

        function setEntryMode() {
            document.PdfInfoForm.pdfPageNumber.value = curPage;
            choose('defaultEntryMode', 'entryModeList');
        }

        function setQueue() {
            choose('defaultQueue', 'queueList');
        }

        /** Every change of the document has an address of its own, and its answer is this page again. */
        function changePdf(change, pdfNo, pdfDir, pdfName, page) {
            var form = document.PdfInfoForm;
            form.action = '${carlos:forJavaScript(ctx)}/documentManager/IncomingDocs' + change;
            form.pdfNo.value = pdfNo;
            form.pdfDir.value = pdfDir;
            form.pdfName.value = pdfName;
            form.pdfPageNumber.value = page;
            form.submit();
        }

        function rotatePdf(pdfNo, pdfDir, pdfName, degrees) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                document.PdfInfoForm.degrees.value = degrees;
                changePdf('RotatePage', pdfNo, pdfDir, pdfName, curPage);
            }
        }

        function rotateAllPagePdf(pdfNo, pdfDir, pdfName, degrees) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                document.PdfInfoForm.degrees.value = degrees;
                changePdf('RotateAllPages', pdfNo, pdfDir, pdfName, curPage);
            }
        }

        function deletePdf(pdfNo, pdfDir, pdfName) {
            if (pdfNo <= 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                var answer = confirm("<fmt:message key="dms.incomingDocs.areYouSureToDelete"/>" + pdfName + " ?");
                if (answer) {
                    // The next document takes the place of this one and opens at its first page.
                    changePdf('DeletePdf', pdfNo, pdfDir, pdfName, 1);
                }
            }
        }

        function deletePagePdf(pdfNo, pdfDir, pdfName) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToDelete"/>");
            } else if (totalPage == 1) {
                alert("<fmt:message key="dms.incomingDocs.onlyOneToDeleteUseDeletePDF"/>");
            } else {
                var answer = confirm("<fmt:message key="dms.incomingDocs.areYouSureToDeletePage"/>" + curPage);
                if (answer) {
                    changePdf('DeletePage', pdfNo, pdfDir, pdfName, curPage);
                }
            }
        }

        function extractPagePdf(pdfNo, pdfDir, pdfName) {
            if (totalPage <= 1) {
                alert("<fmt:message key="dms.incomingDocs.nothingToExtract"/>");
            } else {
                var range = prompt("<fmt:message key="dms.incomingDocs.enterPagesToExtract"/> ", "1-" + curPage);
                if (range === null) return;
                range = range.trim();
                var validPages = range.length > 0;
                var selectedPages = new Set();
                var ranges = range.split(',');
                for (var i = 0; validPages && i < ranges.length; i++) {
                    var match = /^([0-9]+)(?:-([0-9]+))?$/.exec(ranges[i].trim());
                    if (!match) {
                        validPages = false;
                        break;
                    }
                    var first = Number(match[1]);
                    var last = match[2] === undefined ? first : Number(match[2]);
                    // Check bounds before expanding: user input must never determine
                    // an unbounded loop or allocate a sparse array with a huge index.
                    if (!Number.isSafeInteger(first) || !Number.isSafeInteger(last)
                            || first < 1 || last < first || last > totalPage) {
                        validPages = false;
                        break;
                    }
                    for (var pageNumber = first; pageNumber <= last; pageNumber++) {
                        selectedPages.add(pageNumber);
                    }
                }
                validPages = validPages && selectedPages.size > 0 && selectedPages.size < totalPage;

                if (validPages) {
                    document.PdfInfoForm.pdfExtractPageNumber.value = range;
                    changePdf('ExtractPages', pdfNo, pdfDir, pdfName, curPage);
                } else {
                    alert("<fmt:message key="dms.incomingDocs.invalidPages"/>");
                }
            }
        }

        function printPdf(queueId, pdfDir, pdfName) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                var url = '${carlos:forJavaScript(ctx)}/documentManager/ManageDocumentDisplayIncoming'
                    + '?pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName);
                popupPage(700, 960, url);
            }
        }

        // The explanation belongs to the disabled state only. checkSave() in
        // demographicProviderAutocomplete.js can re-disable the button when the typed
        // value no longer matches a selected patient, so both the visible help and the
        // tooltip are synchronized after each state change.
        function syncSaveTooltip() {
            var saveObj = document.getElementById('save');
            var saveHelp = document.getElementById('save-disabled-help');
            if (saveObj.disabled) {
                saveObj.setAttribute('title', saveObj.getAttribute('data-disabled-title'));
                saveObj.setAttribute('aria-describedby', 'save-disabled-help');
                saveHelp.hidden = false;
            } else {
                saveObj.removeAttribute('title');
                saveObj.removeAttribute('aria-describedby');
                saveHelp.hidden = true;
            }
        }

        // An MRP on the provider list belongs to the chosen patient and leaves with that patient.
        // Providers picked by hand stay.
        function choosePatient(demographicNo, label, MRPNo, MRPName) {
            var demogObj = document.getElementById('demofind');
            if (demogObj.value !== demographicNo) {
                removeMRP();
            }
            demogObj.value = demographicNo;
            document.getElementById('MRPNo').value = MRPNo;
            document.getElementById('MRPName').value = MRPName;

            document.getElementById('autocompletedemo').value = label;
            selectedDemos.push(label);

            document.getElementById('save').disabled = false;
            syncSaveTooltip();

            if (document.PdfInfoForm.pdfDir.value != "File" && MRPNo.length > 0) {
                flagMRP();
            }
        }

        function removeMRP() {
            document.getElementById('providerList').querySelectorAll('[data-mrp]').forEach(function (line) {
                line.remove();
            });
        }

        function flagMRP() {
            removeMRP();
            var line = addflagprovider(document.getElementById('MRPName').value,
                "(<fmt:message key="dms.incomingDocs.MRP"/>)", document.getElementById('MRPNo').value);
            line.dataset.mrp = 'true';
        }

        function getWidth() {
            var myWidth = 0;
            if (typeof (window.innerWidth) == 'number') {
                //Non-IE
                myWidth = window.innerWidth;
            } else if (document.documentElement && document.documentElement.clientWidth) {
                //IE 6+ in 'standards compliant mode'
                myWidth = document.documentElement.clientWidth;
            } else if (document.body && document.body.clientHeight) {
                //IE 4 compatible
                myWidth = document.body.clientWidth;
            }
            return myWidth;
        }


        function getHeight() {
            var myHeight = 0;
            if (typeof (window.innerHeight) == 'number') {
                //Non-IE
                myHeight = window.innerHeight;
            } else if (document.documentElement && document.documentElement.clientHeight) {
                //IE 6+ in 'standards compliant mode'
                myHeight = document.documentElement.clientHeight;
            } else if (document.body && (document.body.clientHeight)) {
                //IE 4 compatible
                myHeight = document.body.clientHeight;
            }
            return myHeight;
        }

        function showPageImg(queueId, pdfDir, pdfName, pn) {
            var url = "";
            var height = 700;
            if (getHeight() > 750) {
                height = getHeight() - 50;
            }

            var width = 800;
            if (getWidth() > 1250) {
                width = getWidth() - 450;
            }
            if (pdfName.length === 0) {
                // No viewable document is selected (or its name failed path validation).
                // Show a clear message rather than an empty <iframe src=""> that just
                // renders as a blank right-hand pane with no explanation.
                document.getElementById('pgnum') ? document.getElementById('pgnum').innerHTML = '' : '';
                document.getElementById('docdisp') ? document.getElementById('docdisp').innerHTML = '<div style="padding:16px;color:#555;">No document is available to preview.</div>' : '';
            } else {
                document.getElementById('pgnum').innerHTML = pn + ' of <span class="${incoming.pages() gt 1 ? "multiPage" : "singlePage"}">' + totalPage + '</span>';

                if (document.PdfInfoForm.imageType.value === "Pdf") {
                    url = '${carlos:forHtmlAttribute(ctx)}' + '/documentManager/ManageDocumentViewIncomingPagePdf'
                        + '?curPage=' + pn + '&pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName) + "#view=fitV";
                } else {
                    url = '${carlos:forHtmlAttribute(ctx)}' + '/documentManager/ManageDocumentViewIncomingPageImage'
                        + '?curPage=' + pn + '&pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName);
                }
                document.getElementById('docdisp').innerHTML = '<iframe	src="' + url + '"  width="' + (width) + '" height="' + (height) + '" ></iframe>';
            }
        }

        function nextPage(queueId, pdfDir, pdfName) {
            curPage++;
            if (curPage >= totalPage) {
                curPage = totalPage;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function prevPage(queueId, pdfDir, pdfName) {
            curPage--;
            if (curPage < 1) {
                curPage = 1;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function firstPage(queueId, pdfDir, pdfName) {
            if (totalPage > 0) {
                curPage = 1;
            } else {
                curPage = 0;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function lastPage(queueId, pdfDir, pdfName) {
            curPage = totalPage;
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function selectDocDesc(desc) {
            var docDescObj = document.getElementById('documentDescription');
            docDescObj.value = desc;
        }

        function selectDocType(num) {
            var selObj = document.getElementById('docType');
            selObj.selectedIndex = num;
            addDocumentDescriptionTemplateButton();
        }


        function trim(stringToTrim) {
            return stringToTrim.replace(/^\s+|\s+$/g, "");
        }

        function checkDocument() {
            var n = "<carlos:encode value='${incoming.name()}' context="javaScriptBlock"/>";
            if (n.length == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToSave"/>");
                return false;
            }


            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToSave"/>");
                return false;
            }

            var selObj = document.getElementById('docType');
            var selIndex = selObj.selectedIndex;
            if (selIndex == 0) {
                alert("<fmt:message key="dms.incomingDocs.missingDocumentType"/>");
                return false;
            }

            var docDescObj = document.getElementById('documentDescription');

            var a = trim(docDescObj.value);
            if (a.length == 0) {
                alert("<fmt:message key="dms.incomingDocs.missingDocumentDescription"/>");
                return false;
            }
            // document.docdesc counts code points (utf8mb4), as Array.from does, so an emoji is one
            // character. ManageDocumentController refuses a longer description too; that is the check that holds.
            if (Array.from(docDescObj.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > <%= Document.DESCRIPTION_MAX_LENGTH %>) {
                <fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
                alert('${carlos:forJavaScript(msgDescriptionTooLongText)}');
                docDescObj.focus();
                return false;
            }


            if (!validDate("observationDate")) {
                alert("<fmt:message key="dms.incomingDocs.invalidDate"/>");
                return false;
            }

            if (document.PdfInfoForm.pdfDir.value != "File") {
                var flagproviderObj = document.getElementsByName('flagproviders');
                if (flagproviderObj.length == 0) {
                    if (!confirm("<fmt:message key="dms.incomingDocs.saveWithoutFlagging"/>")) {
                        return false;
                    }
                }
            }


            document.getElementById('lastdemographic_no').value = document.getElementById('demofind').value;
            return true;
        }

        function removeThisProv(th) {
            var parent = th.parentNode;
            var parent1 = parent.parentNode;
            parent1.removeChild(parent);
        }

        function loadMaster() {
            var demogObj = document.getElementById('demofind');
            var demo = demogObj.value;
            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                popupPage(710, 1024, '${carlos:forJavaScript(ctx)}/demographic/DemographicEdit?demographic_no=' + demo + '');
            }
        }

        function loadApptHistory() {
            var demogObj = document.getElementById('demofind');
            var demo = demogObj.value;

            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                popupPage(710, 1024, '${carlos:forJavaScript(ctx)}/demographic/DemographicApptHistory?demographic_no=' + encodeURIComponent(demo) + '&orderby=appttime&dboperation=appt_history&limit1=0&limit2=25');
            }
        }

        function setDescriptionIfEmpty() {
            var docDescObj = document.getElementById('documentDescription');

            var a = trim(docDescObj.value);
            if (a.length == 0) {
                docDescObj.value = document.getElementById('docSubClass').value;
            }

        }

        window.onload = function () {
            // Vanilla autocomplete replacing Autocompleter.Local
            (function() {
                var input = document.getElementById('docSubClass');
                var dropdown = document.getElementById('docSubClass_list');
                if (!input || !dropdown) return;
                input.addEventListener('input', function() {
                    var val = input.value.toLowerCase();
                    while (dropdown.firstChild) { dropdown.removeChild(dropdown.firstChild); }
                    if (val.length === 0) { dropdown.style.display = 'none'; return; }
                    var matches = docSubClassList.filter(function(item) {
                        return item.toLowerCase().indexOf(val) !== -1;
                    });
                    if (matches.length === 0) { dropdown.style.display = 'none'; return; }
                    var ul = document.createElement('ul');
                    matches.forEach(function(match) {
                        var li = document.createElement('li');
                        li.textContent = match;
                        li.style.cursor = 'pointer';
                        li.addEventListener('mousedown', function(e) {
                            e.preventDefault();
                            input.value = match;
                            dropdown.style.display = 'none';
                        });
                        li.addEventListener('mouseover', function() { li.classList.add('selected'); });
                        li.addEventListener('mouseout', function() { li.classList.remove('selected'); });
                        ul.appendChild(li);
                    });
                    dropdown.appendChild(ul);
                    dropdown.style.display = 'block';
                });
                input.addEventListener('blur', function() {
                    setTimeout(function() { dropdown.style.display = 'none'; }, 200);
                });
            })();
            setupDocDescriptionTypeahead(null);
        }

        var docSubClassList = [
            <c:forEach items="${incoming.subClasses()}" var="subClass" varStatus="place">
            "<carlos:encode value='${subClass}' context="javaScriptBlock"/>"${place.last ? '' : ','}
            </c:forEach>
        ];

        if (typeof (window.external) != 'undefined') {
            //yes, this is evil browser sniffing, but only IE has this bug
            document.getElementsByName = function (name, tag) {
                if (!tag) {
                    tag = '*';
                }

                var elems = document.getElementsByTagName(tag);
                var res = [];
                var att = "";
                //alert("len:"+elems.length+" "+name);
                for (var i = 0; i < elems.length; i++) {
                    att = elems[i].getAttribute('name');
                    //alert(att);
                    if (att == name) {
                        //      alert("att"+att);
                        res.push(elems[i]);
                        //    alert("elem"+elems[i]);
                    }
                }
                return res;
            }

        }

        renderCalendar = function (id, inputFieldId) {
            Calendar.setup({inputField: inputFieldId, ifFormat: "%Y-%m-%d", showsTime: false, button: id});
        }


        function addMRP() {
            var MRPNo = document.getElementById('MRPNo').value;
            var demo = document.getElementById('demofind').value;
            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                if (MRPNo != null && MRPNo.length > 0) {
                    flagMRP();
                } else {
                    alert("<fmt:message key="dms.incomingDocs.noMRP"/>");
                }
            }
        }

        function addDocumentDescriptionTemplateButton() {
            if (document.PdfInfoForm.entryMode.value == "Fast") {
                var bdoc;
                var docDescriptionList;
                var docType = document.getElementById('docType').options[document.getElementById('docType').selectedIndex].value;

                docDescriptionList = document.getElementById('docDescriptionList');
                while (docDescriptionList.hasChildNodes()) {
                    docDescriptionList.removeChild(docDescriptionList.lastChild);
                }

                var url = "${carlos:forHtmlAttribute(ctx)}/DocumentDescriptionTemplateByDocType";
                var data = 'doctype=' + encodeURIComponent(docType) + "&providerNo=<carlos:encode value='${incoming.providerNo()}' context="javaScript"/>&useDocumentDescriptionTemplateType=<carlos:encode value='${incoming.templateType()}' context="javaScript"/>";
                var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
                var csrfToken = csrfEl ? csrfEl.value : '';
                fetch(url, {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded',
                        'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': csrfToken
                    },
                    credentials: 'same-origin',
                    body: data
                })
                .then(function(response) {
                    if (!response.ok || response.redirected) throw new Error('Description shortcuts request failed');
                    return response.json();
                })
                .then(function(json) {
                    if (json != null) {
                        for (var i = 0; i < json.documentDescriptionTemplate.length; i++) {
                            bdoc = document.createElement('input');
                            bdoc.setAttribute("type", "button");
                            bdoc.setAttribute("value", json.documentDescriptionTemplate[i].descriptionShortcut);
                            var description = json.documentDescriptionTemplate[i].description;
                            bdoc.setAttribute("title", description);
                            bdoc.onclick = (function(desc) {
                                return function() { selectDocDesc(desc); };
                            })(description);
                            document.getElementById('docDescriptionList').appendChild(bdoc);
                        }
                    }
                })
                .catch(function() {
                    // Say so instead of leaving an empty row: a refused or failed read is otherwise
                    // indistinguishable from a type with no shortcuts (issue #5057).
                    var note = document.createElement('span');
                    note.className = 'text-danger small';
                    note.textContent = '<fmt:message key="dms.incomingDocs.descriptionShortcutsUnavailable" var="descriptionShortcutsUnavailable"/><carlos:encode value="${descriptionShortcutsUnavailable}" context="javaScript"/>';
                    document.getElementById('docDescriptionList').appendChild(note);
                });
            }
        }
    </script>
</head>
<body>
<div class="page-header-bar">
    <h4 class="page-header-title"><fmt:message key="inboxmanager.document.incomingDocs"/></h4>
    <button type="button" class="btn btn-secondary btn-sm" onclick="window.close();">Back</button>
</div>
<div id="incoming-docs-wrapper" class="container-fluid">
    <table>
        <tr style="display: flex;">
            <td align="left" valign="top">
                <form method="post" name="PdfInfoForm" action="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewIncomingDocs">
                    <input type="hidden" name="pdfNo" value="${incoming.number()}">
                    <input type="hidden" name="pdfDir" value="<carlos:encode value='${incoming.folder()}' context="htmlAttribute"/>">
                    <input type="hidden" name="pdfName" value="<carlos:encode value='${incoming.name()}' context="htmlAttribute"/>">
                    <input type="hidden" name="sourceRevision" value="<carlos:encode value='${incoming.revision()}' context="htmlAttribute"/>">
                    <input type="hidden" name="queueId" value="<carlos:encode value='${incoming.queueId()}' context="htmlAttribute"/>">
                    <input type="hidden" name="pdfPageNumber" value="1">
                    <input type="hidden" name="pdfExtractPageNumber" value="">
                    <input type="hidden" name="degrees" value="">
                    <input type="hidden" name="imageType" value="<carlos:encode value='${incoming.viewAs()}' context="htmlAttribute"/>">
                    <input type="hidden" name="entryMode" value="<carlos:encode value='${incoming.entryMode()}' context="htmlAttribute"/>">
                    <%-- Sent only when something is chosen, see choose(). --%>
                    <input type="hidden" name="defaultQueue" disabled>
                    <input type="hidden" name="defaultImageType" disabled>
                    <input type="hidden" name="defaultEntryMode" disabled>
                    <table width="350">
                        <c:if test="${not empty incoming.error()}">
                        <tr>
                            <td><div class="alert alert-danger py-1 px-2 mb-1" role="alert"><carlos:encode value='${incoming.error()}' context="html"/></div></td>
                        </tr>
                        </c:if>
                        <tr>
                            <td><fmt:message key="dms.incomingDocs.queue"/>:
                                <select id="queueList" name="queueList" onchange="setQueue();" class="form-select form-select-sm" style="display:inline-block;width:auto;">
                                    <c:forEach items="${incoming.queues()}" var="queue">
                                    <option value="${queue.id()}" ${queue.id() eq incoming.queueId() ? 'selected' : ''}><carlos:encode value='${queue.name()}' context="html"/></option>
                                    </c:forEach>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <div class="d-flex gap-1 flex-wrap">
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Fax');"><fmt:message key="dms.incomingDocs.fax"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Mail');"><fmt:message key="dms.incomingDocs.mail"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','File');"><fmt:message key="dms.incomingDocs.file"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Refile');"><fmt:message key="dms.incomingDocs.refile"/></button>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fieldset>
                                    <legend>[<carlos:encode value='${incoming.folder()}' context="html"/>]: <c:choose><c:when test="${incoming.number() eq 0}"><fmt:message key="dms.incomingDocs.noFile"/></c:when><c:otherwise> ${incoming.number()}/ ${incoming.files().size()}
                                        <b><carlos:encode value='${incoming.name()}' context="html"/></b></c:otherwise></c:choose></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="0" name="SelectPdfList"
                                                        id="SelectPdfList" onchange="loadSelectedPdf('<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>');">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPDF"/></option>
                                                    <c:forEach items="${incoming.files()}" var="file" varStatus="place">
                                                    <option value="<carlos:encode value='${file.name()}' context="htmlAttribute"/>" title="<carlos:encode value='${file.name()}' context="htmlAttribute"/>">${place.count}
                                                        ) <carlos:encode value='${file.modified()}' context="html"/>
                                                    </option>
                                                    </c:forEach>
                                                </select></td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('${incoming.number() - 1}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('${incoming.number() + 1}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('${incoming.files().size()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="printPdf('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="global.btnPrint"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" onclick="deletePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.deletePDF"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                                <fieldset>
                                    <legend><fmt:message key="dms.incomingDocs.page"/></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="1" name="SelectPageList"
                                                        id="SelectPageList"
                                                        onchange="loadSelectedPage('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPage"/></option>
                                                    <c:forEach begin="1" end="${incoming.pages()}" var="page">
                                                    <option value="${page}">${page}</option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" id="firstP" class="btn btn-outline-secondary btn-sm" onclick="firstPage('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="prevPage('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="nextPage('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="lastPage('<carlos:encode value='${incoming.queueId()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateThisPage"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','180');">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','90');">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','-90');">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateAllPages"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','180');">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','90');">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>','-90');">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="extractPagePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.extractPage"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" onclick="deletePagePdf('${incoming.number()}','<carlos:encode value='${incoming.folder()}' context="javaScriptAttribute"/>','<carlos:encode value='${incoming.name()}' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.deletePage"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                            </td>
                        </tr>
                    </table>
                </form>
                <fieldset>
                    <legend><fmt:message key="dms.incomingDocs.dataEntryMode"/>:
                        <select tabIndex="2" name="entryModeList" id="entryModeList"
                                onchange="setEntryMode();">
                            <option value="Normal" ${incoming.entryMode() eq 'Normal' ? 'selected' : ''} ><fmt:message key="dms.incomingDocs.normal"/></option>
                            <option value="Fast" ${incoming.entryMode() eq 'Fast' ? 'selected' : ''} ><fmt:message key="dms.incomingDocs.fast"/></option>
                        </select>
                    </legend>
                    <fmt:message key="faxAnnotateViewer.status.documentServerBusy" var="incomingWaitMessage"/>
                    <fmt:message key="faxAnnotateViewer.alert.saveUnconfirmed" var="incomingUnconfirmedMessage"/>
                    <fmt:message key="faxAnnotateViewer.status.saving" var="incomingSavingMessage"/>
                    <form id="forms_" method="post" action="ManageDocumentAddIncoming" data-incoming-filing="true"
                          data-saving-message="<carlos:encode value='${incomingSavingMessage}' context="htmlAttribute"/>"
                          data-wait-message="<carlos:encode value='${incomingWaitMessage}' context="htmlAttribute"/>"
                          data-unconfirmed-message="<carlos:encode value='${incomingUnconfirmedMessage}' context="htmlAttribute"/>">
                        <input type="hidden" name="pdfDir" value="<carlos:encode value='${incoming.folder()}' context="htmlAttribute"/>">
                        <input type="hidden" name="pdfName" value="<carlos:encode value='${incoming.name()}' context="htmlAttribute"/>">
                        <input type="hidden" name="sourceRevision" value="<carlos:encode value='${incoming.revision()}' context="htmlAttribute"/>">
                        <input type="hidden" name="queueId" value="<carlos:encode value='${incoming.queueId()}' context="htmlAttribute"/>">
                        <input type="hidden" name="pdfNo" value="${incoming.number()}">
                        <input type="hidden" name="queue" value="1">
                        <input type="hidden" name="lastdemographic_no" id="lastdemographic_no" value="">
                        <input type="hidden" name="entryMode" value="<carlos:encode value='${incoming.entryMode()}' context="htmlAttribute"/>">
                        <input type="hidden" name="imageType" value="<carlos:encode value='${incoming.viewAs()}' context="htmlAttribute"/>">
                        <table border="0" width="350">
                            <c:if test="${fast}">
                            <tr>
                                <td colspan="2" width="350">
                                    <c:forEach items="${incoming.documentTypes()}" var="documentType" varStatus="place">
                                    <input type="button" value="<carlos:encode value='${fn:substring(documentType, 0, 3)}' context="htmlAttribute"/>"
                                           title="<carlos:encode value='${documentType}' context="htmlAttribute"/>" onclick="selectDocType(${place.count});">
                                    </c:forEach>
                                </td>
                            </tr>
                            </c:if>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.type"/>:</td>
                                <td>
                                    <select tabIndex="3" name="docType" id="docType"
                                            onchange="addDocumentDescriptionTemplateButton()">
                                        <option value=""><fmt:message key="dms.incomingDocs.selectType"/></option>
                                        <c:forEach items="${incoming.documentTypes()}" var="documentType">
                                        <option value="<carlos:encode value='${documentType}' context="htmlAttribute"/>"><carlos:encode value='${documentType}' context="html"/>
                                        </option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.class"/>:</td>
                                <td><select name="docClass" id="docClass">
                                    <option value=""><fmt:message key="dms.incomingDocs.selectClass"/></option>
                                    <c:forEach items="${incoming.classes()}" var="documentClass">
                                    <option value="<carlos:encode value='${documentClass}' context="htmlAttribute"/>"><carlos:encode value='${documentClass}' context="html"/>
                                    </option>
                                    </c:forEach>
                                </select>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.docSubClass"/>:
                                    <input type="text" name="docSubClass" id="docSubClass" style="width:100%;">
                                    <div class="autocomplete_style" id="docSubClass_list"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <div id="docDescriptionList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><label for="documentDescription"><fmt:message key="dms.incomingDocs.description"/>:</label></td>
                            </tr>
                            <tr>
                                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                                     runs. checkDocument() and ManageDocumentController refuse a description longer than
                                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                                <td colspan="2"><input tabIndex="4" type="text" style="width:100%;"
                                                       id="documentDescription" name="documentDescription" value=""
                                                       onfocus="setDescriptionIfEmpty();"/></td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.obsDate"/>:
                                    <a id="obsdate" onmouseover="renderCalendar(this.id,'observationDate' );"
                                       href="javascript:void(0);"><img title="Calendar"
                                                                       src="${carlos:forHtmlAttribute(ctx)}/images/cal.gif"
                                                                       alt="Calendar" border="0"/></a></td>
                                <td>
                                    <input tabIndex="5" id="observationDate" name="observationDate"
                                           type="text" maxlength="10" size="10" value="${incoming.today()}">
                                </td>
                            </tr>
                            <c:if test="${fast}">
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.lastPatients"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <c:forEach items="${incoming.recentPatients()}" var="patient">
                                    <input type="button" value="<carlos:encode value='${patient.label()}' context="htmlAttribute"/>"
                                           id="demvalueid${patient.number()}"
                                           onclick="choosePatient('${patient.number()}','<carlos:encode value='${patient.label()}' context="javaScriptAttribute"/>','<carlos:encode value='${patient.providerNo()}' context="javaScriptAttribute"/>','<carlos:encode value='${patient.providerName()}' context="javaScriptAttribute"/>')"/>
                                    </c:forEach>
                                </td>
                            </tr>
                            </c:if>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.demographic"/>: <input type="button"
                                                                                                           value="M"
                                                                                                           onclick="loadMaster()">
                                    <input type="button" value="H" onclick="loadApptHistory();">
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input id="saved" type="hidden" name="saved" value="false"/>
                                    <input type="hidden" name="demog" value="-1" id="demofind"/>
                                    <input tabIndex="6" type="text" id="autocompletedemo"
                                           onchange="checkSave('');syncSaveTooltip();" name="demographicKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choices" class="autocomplete"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><input type="button" id="createNewDemo"
                                                       value="<fmt:message key="dms.incomingDocs.createNewDemographic"/>"
                                                       onclick="popupPage(700,960,'${carlos:forHtmlAttribute(ctx)}/demographic/ViewDemographicAddARecordHtm','demographic')"/>
                                </td>
                            </tr>
                            <tr>
                                <td valign="top" colspan="2"><fmt:message key="dms.incomingDocs.flagProvider"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input type="hidden" name="provi" id="provfind"/>
                                    <input type="hidden" name="MRPNo" id="MRPNo"/>
                                    <input type="hidden" name="MRPName" id="MRPName"/>
                                    <input type="button" value="MRP" onclick="addMRP();">
                                    <c:forEach items="${incoming.recentProviders()}" var="recent">
                                    <input type="button" value="<carlos:encode value='${recent.initials()}' context="htmlAttribute"/>"
                                           title="<carlos:encode value='${recent.firstName()} ${recent.lastName()}' context="htmlAttribute"/>"
                                           onclick="addflagprovider('<carlos:encode value='${recent.firstName()}' context="javaScriptAttribute"/>','<carlos:encode value='${recent.lastName()}' context="javaScriptAttribute"/>','<carlos:encode value='${recent.number()}' context="javaScriptAttribute"/>');">
                                    </c:forEach>

                                    <input tabIndex="7" type="text" id="autocompleteprov"
                                           name="ProvKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choicesprov" class="autocomplete"></div>
                                    <div id="providerList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2" align="left">
                                    <fmt:message key="dms.incomingDocs.selectPatientToSave" var="selectPatientToSaveMessage"/>
                                    <button type="submit" onclick="return checkDocument();" name="save"
                                            tabIndex="8" id="save" disabled class="btn btn-primary btn-sm"
                                            title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            data-disabled-title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            aria-describedby="save-disabled-help"><fmt:message key="inboxmanager.document.SaveAndNext"/></button>
                                    <p id="incoming-filing-status" role="status" aria-live="polite"></p>
                                    <div id="save-disabled-help" class="form-text text-muted">
                                        <carlos:encode value='${selectPatientToSaveMessage}' context="html"/>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </form>
                </fieldset>
            </td>
            <td class="topalign">
                <div>
                    <c:if test="${incoming.number() gt 0}">Page : <b id="pgnum">${incoming.page()} <fmt:message key="dms.incomingDocs.of"/><span
                        class="${incoming.pages() gt 1 ? "multiPage" : "singlePage"}"> ${incoming.pages()} </span></b></c:if>
                    <fmt:message key="dms.incomingDocs.viewAs"/>:
                    <select tabIndex="9" name="imageTypeList" id="imageTypeList"
                            onchange="setImageType();">
                        <option value="Pdf" ${incoming.viewAs() eq 'Pdf' ? 'selected' : ''} ><fmt:message key="dms.incomingDocs.PDF"/></option>
                        <option value="Image" ${incoming.viewAs() eq 'Image' ? 'selected' : ''} ><fmt:message key="dms.incomingDocs.image"/></option>
                    </select>
                </div>
                <div id="docdisp"></div>
            </td>
        </tr>
        <script type="text/javascript">
            initProviderAutocomplete("#autocompleteprov", "${carlos:forHtmlAttribute(ctx)}",
                function (providerNo, firstName, lastName) {
                    document.getElementById('provfind').value = providerNo;
                    addflagprovider(firstName, lastName, providerNo);
                    document.getElementById('autocompleteprov').value = '';
                });

            function addflagprovider(pfirstname, plastname, provider_no) {
                var link = document.createElement('a');
                link.id = "removeProv";
                link.onclick = function () { removeThisProv(this); };
                link.appendChild(document.createTextNode(" -remove- "));

                var wrapper = document.createElement('div');
                wrapper.appendChild(document.createTextNode(pfirstname + " " + plastname));

                var hidden = document.createElement('input');
                hidden.type = "hidden";
                hidden.name = "flagproviders";
                hidden.value = provider_no;

                wrapper.appendChild(hidden);
                wrapper.appendChild(link);
                document.getElementById('providerList').appendChild(wrapper);
                return wrapper;
            }

            if (document.getElementById("autocompletedemo") && document.getElementById("autocomplete_choices")) {
                initDemographicAutocomplete("#autocompletedemo", "${carlos:forHtmlAttribute(ctx)}",
                    function (demographicNo, formattedName, formattedDob, status, item) {
                        choosePatient(demographicNo, formattedName + " (" + formattedDob + ")",
                            item.providerNo || '', item.providerName || '');
                    });
            }
        </script>
    </table>
</div>
<script type="text/javascript">
    showPageImg('<carlos:encode value='${incoming.queueId()}' context="javaScriptBlock"/>', '<carlos:encode value='${incoming.folder()}' context="javaScriptBlock"/>', '<carlos:encode value='${incoming.name()}' context="javaScriptBlock"/>', '${incoming.page()}');
</script>

<script src="${carlos:forHtmlAttribute(ctx)}/js/incomingDocumentFiling.js"></script>
</body>
</html>
