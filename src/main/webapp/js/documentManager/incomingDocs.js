/*
 * Copyright (c) 2012- Centre de Medecine Integree
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from incomingDocs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    "use strict";

    var curPage = 0;
    var totalPage = 0;
    var settings = {};
    var docSubClassList = [];
    var msgs = {};

    function popupPage(vheight, vwidth, varpage) {
        var page = "" + varpage;
        var windowprops = "height=" + vheight + ",width=" + vwidth
            + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=0,top=0,left=0";
        var popup = window.open(page, "PopUp", windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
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

    function loadSelectedPdf(pdfDir) {
        var seldocobj = document.getElementById("SelectPdfList");
        var pdfNo = seldocobj.selectedIndex;
        if (pdfNo > 0) {
            loadPdf(pdfNo, pdfDir);
        } else {
            alert(msgs.nothingSelected);
        }
    }

    function loadSelectedPage(queueId, pdfDir, pdfName) {
        var seldocobj = document.getElementById("SelectPageList");
        var pageNo = seldocobj.selectedIndex;
        if (pageNo > 0) {
            curPage = pageNo;
            showPageImg(queueId, pdfDir, pdfName, curPage);
        } else {
            alert(msgs.nothingSelected);
        }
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
        choose("defaultImageType", "imageTypeList");
    }

    function setEntryMode() {
        document.PdfInfoForm.pdfPageNumber.value = curPage;
        choose("defaultEntryMode", "entryModeList");
    }

    function setQueue() {
        choose("defaultQueue", "queueList");
    }

    /** Every change of the document has an address of its own, and its answer is this page again. */
    function changePdf(change, pdfNo, pdfDir, pdfName, page) {
        var form = document.PdfInfoForm;
        form.action = settings.contextPath + "/documentManager/IncomingDocs" + change;
        form.pdfNo.value = pdfNo;
        form.pdfDir.value = pdfDir;
        form.pdfName.value = pdfName;
        form.pdfPageNumber.value = page;
        form.submit();
    }

    function rotatePdf(pdfNo, pdfDir, pdfName, degrees) {
        if (totalPage === 0) {
            alert(msgs.selectDocumentFirst);
        } else {
            document.PdfInfoForm.degrees.value = degrees;
            changePdf("RotatePage", pdfNo, pdfDir, pdfName, curPage);
        }
    }

    function rotateAllPagePdf(pdfNo, pdfDir, pdfName, degrees) {
        if (totalPage === 0) {
            alert(msgs.selectDocumentFirst);
        } else {
            document.PdfInfoForm.degrees.value = degrees;
            changePdf("RotateAllPages", pdfNo, pdfDir, pdfName, curPage);
        }
    }

    function deletePdf(pdfNo, pdfDir, pdfName) {
        if (Number(pdfNo) <= 0) {
            alert(msgs.selectDocumentFirst);
        } else {
            var answer = confirm(msgs.areYouSureToDelete + pdfName + " ?");
            if (answer) {
                // The next document takes the place of this one and opens at its first page.
                changePdf("DeletePdf", pdfNo, pdfDir, pdfName, 1);
            }
        }
    }

    function deletePagePdf(pdfNo, pdfDir, pdfName) {
        if (totalPage === 0) {
            alert(msgs.nothingToDelete);
        } else if (totalPage === 1) {
            alert(msgs.onlyOneToDeleteUseDeletePdf);
        } else {
            var answer = confirm(msgs.areYouSureToDeletePage + curPage);
            if (answer) {
                changePdf("DeletePage", pdfNo, pdfDir, pdfName, curPage);
            }
        }
    }

    function extractPagePdf(pdfNo, pdfDir, pdfName) {
        if (totalPage <= 1) {
            alert(msgs.nothingToExtract);
            return;
        }
        var range = prompt(msgs.enterPagesToExtract + " ", "1-" + curPage);
        if (range === null) {
            return;
        }
        range = range.trim();
        var validPages = range.length > 0;
        var selectedPages = new Set();
        var ranges = range.split(",");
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
            changePdf("ExtractPages", pdfNo, pdfDir, pdfName, curPage);
        } else {
            alert(msgs.invalidPages);
        }
    }

    function printPdf(queueId, pdfDir, pdfName) {
        if (totalPage === 0) {
            alert(msgs.selectDocumentFirst);
        } else {
            var url = settings.contextPath + "/documentManager/ManageDocumentDisplayIncoming"
                + "?pdfDir=" + encodeURIComponent(pdfDir)
                + "&queueId=" + encodeURIComponent(queueId)
                + "&pdfName=" + encodeURIComponent(pdfName);
            popupPage(700, 960, url);
        }
    }

    // The explanation belongs to the disabled state only. checkSave() in
    // demographicProviderAutocomplete.js can re-disable the button when the typed
    // value no longer matches a selected patient, so both the visible help and the
    // tooltip are synchronized after each state change.
    function syncSaveTooltip() {
        var saveObj = document.getElementById("save");
        var saveHelp = document.getElementById("save-disabled-help");
        if (saveObj.disabled) {
            saveObj.setAttribute("title", saveObj.getAttribute("data-disabled-title"));
            saveObj.setAttribute("aria-describedby", "save-disabled-help");
            saveHelp.hidden = false;
        } else {
            saveObj.removeAttribute("title");
            saveObj.removeAttribute("aria-describedby");
            saveHelp.hidden = true;
        }
    }

    function removeThisProv(th) {
        var parent = th.parentNode;
        var parent1 = parent.parentNode;
        parent1.removeChild(parent);
    }

    function addflagprovider(pfirstname, plastname, providerNo) {
        var link = document.createElement("a");
        link.id = "removeProv";
        link.style.cursor = "pointer";
        link.addEventListener("click", function () { removeThisProv(this); });
        link.appendChild(document.createTextNode(" -remove- "));

        var wrapper = document.createElement("div");
        wrapper.appendChild(document.createTextNode(pfirstname + " " + plastname));

        var hidden = document.createElement("input");
        hidden.type = "hidden";
        hidden.name = "flagproviders";
        hidden.value = providerNo;

        wrapper.appendChild(hidden);
        wrapper.appendChild(link);
        document.getElementById("providerList").appendChild(wrapper);
        return wrapper;
    }

    function removeMRP() {
        document.getElementById("providerList").querySelectorAll("[data-mrp]").forEach(function (line) {
            line.remove();
        });
    }

    function flagMRP() {
        removeMRP();
        var line = addflagprovider(document.getElementById("MRPName").value,
            "(" + msgs.mrp + ")", document.getElementById("MRPNo").value);
        line.dataset.mrp = "true";
    }

    // An MRP on the provider list belongs to the chosen patient and leaves with that patient.
    // Providers picked by hand stay.
    function choosePatient(demographicNo, label, mrpNo, mrpName) {
        var demogObj = document.getElementById("demofind");
        if (demogObj.value !== demographicNo) {
            removeMRP();
        }
        demogObj.value = demographicNo;
        document.getElementById("MRPNo").value = mrpNo;
        document.getElementById("MRPName").value = mrpName;

        document.getElementById("autocompletedemo").value = label;
        selectedDemos.push(label);

        document.getElementById("save").disabled = false;
        syncSaveTooltip();

        if (document.PdfInfoForm.pdfDir.value !== "File" && mrpNo.length > 0) {
            flagMRP();
        }
    }

    function getWidth() {
        if (typeof window.innerWidth === "number") {
            return window.innerWidth;
        }
        if (document.documentElement && document.documentElement.clientWidth) {
            return document.documentElement.clientWidth;
        }
        if (document.body && document.body.clientHeight) {
            return document.body.clientWidth;
        }
        return 0;
    }

    function getHeight() {
        if (typeof window.innerHeight === "number") {
            return window.innerHeight;
        }
        if (document.documentElement && document.documentElement.clientHeight) {
            return document.documentElement.clientHeight;
        }
        if (document.body && document.body.clientHeight) {
            return document.body.clientHeight;
        }
        return 0;
    }

    function showPageImg(queueId, pdfDir, pdfName, pn) {
        var height = getHeight() > 750 ? getHeight() - 50 : 700;
        var width = getWidth() > 1250 ? getWidth() - 450 : 800;
        var pgnum = document.getElementById("pgnum");
        var docdisp = document.getElementById("docdisp");
        if (pdfName.length === 0) {
            // No viewable document is selected (or its name failed path validation).
            if (pgnum) {
                pgnum.replaceChildren();
            }
            if (docdisp) {
                var empty = document.createElement("div");
                empty.style.padding = "16px";
                empty.style.color = "#555";
                empty.textContent = "No document is available to preview.";
                docdisp.replaceChildren(empty);
            }
            return;
        }
        if (pgnum) {
            var span = document.createElement("span");
            span.className = totalPage > 1 ? "multiPage" : "singlePage";
            span.textContent = String(totalPage);
            pgnum.replaceChildren(document.createTextNode(pn + " " + (msgs.of || "of") + " "), span);
        }
        var endpoint = document.PdfInfoForm.imageType.value === "Pdf"
            ? "/documentManager/ManageDocumentViewIncomingPagePdf"
            : "/documentManager/ManageDocumentViewIncomingPageImage";
        var url = settings.contextPath + endpoint
            + "?curPage=" + encodeURIComponent(pn)
            + "&pdfDir=" + encodeURIComponent(pdfDir)
            + "&queueId=" + encodeURIComponent(queueId)
            + "&pdfName=" + encodeURIComponent(pdfName)
            + (document.PdfInfoForm.imageType.value === "Pdf" ? "#view=fitV" : "");
        var iframe = document.createElement("iframe");
        iframe.src = url;
        iframe.width = String(width);
        iframe.height = String(height);
        iframe.title = "Incoming document preview";
        if (docdisp) {
            docdisp.replaceChildren(iframe);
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
        curPage = totalPage > 0 ? 1 : 0;
        showPageImg(queueId, pdfDir, pdfName, curPage);
    }

    function lastPage(queueId, pdfDir, pdfName) {
        curPage = totalPage;
        showPageImg(queueId, pdfDir, pdfName, curPage);
    }

    function selectDocDesc(desc) {
        document.getElementById("documentDescription").value = desc;
    }

    function trim(stringToTrim) {
        return stringToTrim.replace(/^\s+|\s+$/g, "");
    }

    function addDocumentDescriptionTemplateButton() {
        if (document.PdfInfoForm.entryMode.value !== "Fast") {
            return;
        }
        var docTypeSelect = document.getElementById("docType");
        var docType = docTypeSelect.options[docTypeSelect.selectedIndex].value;
        var docDescriptionList = document.getElementById("docDescriptionList");
        docDescriptionList.replaceChildren();

        var url = settings.contextPath + "/DocumentDescriptionTemplateByDocType";
        var data = "doctype=" + encodeURIComponent(docType)
            + "&providerNo=" + encodeURIComponent(settings.providerNo || "")
            + "&useDocumentDescriptionTemplateType=" + encodeURIComponent(settings.templateType || "");
        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        var csrfToken = csrfEl ? csrfEl.value : "";
        fetch(url, {
            method: "POST",
            headers: {
                "Content-Type": "application/x-www-form-urlencoded",
                "X-Requested-With": "XMLHttpRequest",
                "CSRF-TOKEN": csrfToken
            },
            credentials: "same-origin",
            body: data
        })
            .then(function (response) {
                if (!response.ok || response.redirected) {
                    throw new Error("Description shortcuts request failed");
                }
                return response.json();
            })
            .then(function (json) {
                if (json != null && Array.isArray(json.documentDescriptionTemplate)) {
                    for (var i = 0; i < json.documentDescriptionTemplate.length; i++) {
                        var item = json.documentDescriptionTemplate[i];
                        var bdoc = document.createElement("input");
                        bdoc.setAttribute("type", "button");
                        bdoc.setAttribute("value", item.descriptionShortcut);
                        var description = item.description;
                        bdoc.setAttribute("title", description);
                        bdoc.addEventListener("click", (function (desc) {
                            return function () { selectDocDesc(desc); };
                        })(description));
                        docDescriptionList.appendChild(bdoc);
                    }
                }
            })
            .catch(function () {
                // Say so instead of leaving an empty row: a refused or failed read is otherwise
                // indistinguishable from a type with no shortcuts (issue #5057).
                var note = document.createElement("span");
                note.className = "text-danger small";
                note.textContent = msgs.descriptionShortcutsUnavailable;
                docDescriptionList.appendChild(note);
            });
    }

    function selectDocType(num) {
        var selObj = document.getElementById("docType");
        selObj.selectedIndex = num;
        addDocumentDescriptionTemplateButton();
    }

    function checkDocument() {
        var n = settings.name || "";
        if (n.length === 0 || totalPage === 0) {
            alert(msgs.nothingToSave);
            return false;
        }
        var selObj = document.getElementById("docType");
        if (selObj.selectedIndex === 0) {
            alert(msgs.missingDocumentType);
            return false;
        }
        var docDescObj = document.getElementById("documentDescription");
        if (trim(docDescObj.value).length === 0) {
            alert(msgs.missingDocumentDescription);
            return false;
        }
        // document.docdesc counts code points (utf8mb4), as Array.from does, so an emoji is one
        // character. ManageDocumentController refuses a longer description too; that is the check that holds.
        if (Array.from(docDescObj.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, "")).length > settings.descriptionMaxLength) {
            alert(msgs.descriptionTooLong);
            docDescObj.focus();
            return false;
        }
        if (!validDate("observationDate")) {
            alert(msgs.invalidDate);
            return false;
        }
        if (document.PdfInfoForm.pdfDir.value !== "File") {
            var flagproviderObj = document.getElementsByName("flagproviders");
            if (flagproviderObj.length === 0 && !confirm(msgs.saveWithoutFlagging)) {
                return false;
            }
        }
        document.getElementById("lastdemographic_no").value = document.getElementById("demofind").value;
        return true;
    }

    function loadMaster() {
        var demo = document.getElementById("demofind").value;
        if (demo === "-1") {
            alert(msgs.selectDemographicFirst);
        } else {
            popupPage(710, 1024, settings.contextPath + "/demographic/DemographicEdit?demographic_no="
                + encodeURIComponent(demo));
        }
    }

    function loadApptHistory() {
        var demo = document.getElementById("demofind").value;
        if (demo === "-1") {
            alert(msgs.selectDemographicFirst);
        } else {
            popupPage(710, 1024, settings.contextPath + "/demographic/DemographicApptHistory?demographic_no="
                + encodeURIComponent(demo) + "&orderby=appttime&dboperation=appt_history&limit1=0&limit2=25");
        }
    }

    function setDescriptionIfEmpty() {
        var docDescObj = document.getElementById("documentDescription");
        if (trim(docDescObj.value).length === 0) {
            docDescObj.value = document.getElementById("docSubClass").value;
        }
    }

    function addMRP() {
        var mrpNo = document.getElementById("MRPNo").value;
        var demo = document.getElementById("demofind").value;
        if (demo === "-1") {
            alert(msgs.selectDemographicFirst);
        } else if (mrpNo != null && mrpNo.length > 0) {
            flagMRP();
        } else {
            alert(msgs.noMrp);
        }
    }

    function initSubClassAutocomplete() {
        var input = document.getElementById("docSubClass");
        var dropdown = document.getElementById("docSubClass_list");
        if (!input || !dropdown) {
            return;
        }
        input.addEventListener("input", function () {
            var val = input.value.toLowerCase();
            dropdown.replaceChildren();
            if (val.length === 0) {
                dropdown.style.display = "none";
                return;
            }
            var matches = docSubClassList.filter(function (item) {
                return item.toLowerCase().indexOf(val) !== -1;
            });
            if (matches.length === 0) {
                dropdown.style.display = "none";
                return;
            }
            var ul = document.createElement("ul");
            matches.forEach(function (match) {
                var li = document.createElement("li");
                li.textContent = match;
                li.style.cursor = "pointer";
                li.addEventListener("mousedown", function (e) {
                    e.preventDefault();
                    input.value = match;
                    dropdown.style.display = "none";
                });
                li.addEventListener("mouseover", function () { li.classList.add("selected"); });
                li.addEventListener("mouseout", function () { li.classList.remove("selected"); });
                ul.appendChild(li);
            });
            dropdown.appendChild(ul);
            dropdown.style.display = "block";
        });
        input.addEventListener("blur", function () {
            setTimeout(function () { dropdown.style.display = "none"; }, 200);
        });
    }

    carlosPage.start("documentManager.incomingDocs", function (root) {
        var data = root.dataset;
        settings = {
            contextPath: data.contextPath || "",
            queueId: data.queueId || "",
            folder: data.folder || "",
            name: data.name || "",
            number: Number(data.number) || 0,
            page: Number(data.page) || 0,
            pages: Number(data.pages) || 0,
            providerNo: data.providerNo || "",
            templateType: data.templateType || "",
            descriptionMaxLength: Number(data.descriptionMaxLength) || 0
        };
        docSubClassList = JSON.parse(data.subClasses || "[]");
        msgs = {
            nothingSelected: data.msgNothingSelected || "",
            selectDocumentFirst: data.msgSelectDocumentFirst || "",
            areYouSureToDelete: data.msgAreYouSureToDelete || "",
            nothingToDelete: data.msgNothingToDelete || "",
            onlyOneToDeleteUseDeletePdf: data.msgOnlyOneToDeleteUseDeletePdf || "",
            areYouSureToDeletePage: data.msgAreYouSureToDeletePage || "",
            nothingToExtract: data.msgNothingToExtract || "",
            enterPagesToExtract: data.msgEnterPagesToExtract || "",
            invalidPages: data.msgInvalidPages || "",
            mrp: data.msgMrp || "",
            of: data.msgOf || "of",
            nothingToSave: data.msgNothingToSave || "",
            missingDocumentType: data.msgMissingDocumentType || "",
            missingDocumentDescription: data.msgMissingDocumentDescription || "",
            descriptionTooLong: data.msgDescriptionTooLong || "",
            invalidDate: data.msgInvalidDate || "",
            saveWithoutFlagging: data.msgSaveWithoutFlagging || "",
            selectDemographicFirst: data.msgSelectDemographicFirst || "",
            noMrp: data.msgNoMrp || "",
            descriptionShortcutsUnavailable: data.msgDescriptionShortcutsUnavailable || ""
        };
        curPage = settings.page;
        totalPage = settings.pages;
        // documentDescriptionTypeahead.js reads global ctx.
        window.ctx = settings.contextPath;

        initSubClassAutocomplete();
        if (typeof setupDocDescriptionTypeahead === "function") {
            setupDocDescriptionTypeahead(null);
        }

        initProviderAutocomplete("#autocompleteprov", settings.contextPath || "",
            function (providerNo, firstName, lastName) {
                document.getElementById("provfind").value = providerNo;
                addflagprovider(firstName, lastName, providerNo);
                document.getElementById("autocompleteprov").value = "";
            });

        if (document.getElementById("autocompletedemo") && document.getElementById("autocomplete_choices")) {
            initDemographicAutocomplete("#autocompletedemo", settings.contextPath || "",
                function (demographicNo, formattedName, formattedDob, status, item) {
                    choosePatient(demographicNo, formattedName + " (" + formattedDob + ")",
                        item.providerNo || "", item.providerName || "");
                });
        }

        showPageImg(settings.queueId || "", settings.folder || "", settings.name || "", curPage);
    });

    // Capture phase guarantees validation runs before incomingDocumentFiling.js submits via fetch.
    document.addEventListener("submit", function (event) {
        if (event.target && event.target.id === "forms_" && !checkDocument()) {
            event.preventDefault();
        }
    }, true);

    carlosPage.on("change", {
        "documentManager.incomingDocs.setQueue": setQueue,
        "documentManager.incomingDocs.loadSelectedPdf": function (control) {
            loadSelectedPdf(control.dataset.folder || settings.folder || "");
        },
        "documentManager.incomingDocs.loadSelectedPage": function () {
            loadSelectedPage(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.setEntryMode": setEntryMode,
        "documentManager.incomingDocs.loadDescriptionTemplates": addDocumentDescriptionTemplateButton,
        "documentManager.incomingDocs.checkPatientSave": function () {
            checkSave("");
            syncSaveTooltip();
        },
        "documentManager.incomingDocs.setImageType": setImageType
    });

    carlosPage.on("focus", {
        "documentManager.incomingDocs.setDescriptionIfEmpty": setDescriptionIfEmpty
    });

    carlosPage.on("mouseenter", {
        "documentManager.incomingDocs.renderCalendar": function (control) {
            Calendar.setup({
                inputField: control.dataset.inputField || "observationDate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: control.id
            });
        }
    });

    carlosPage.on("click", {
        "documentManager.incomingDocs.openCalendar": function (_control, event) {
            event.preventDefault();
        },
        "documentManager.incomingDocs.loadPdf": function (control) {
            loadPdf(control.dataset.pdfNo || "1", control.dataset.pdfDir || settings.folder || "");
        },
        "documentManager.incomingDocs.printPdf": function () {
            printPdf(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.deletePdf": function () {
            deletePdf(settings.number || 0, settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.firstPage": function () {
            firstPage(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.prevPage": function () {
            prevPage(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.nextPage": function () {
            nextPage(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.lastPage": function () {
            lastPage(settings.queueId || "", settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.rotatePdf": function (control) {
            rotatePdf(settings.number || 0, settings.folder || "", settings.name || "",
                control.dataset.degrees || "0");
        },
        "documentManager.incomingDocs.rotateAllPagePdf": function (control) {
            rotateAllPagePdf(settings.number || 0, settings.folder || "", settings.name || "",
                control.dataset.degrees || "0");
        },
        "documentManager.incomingDocs.extractPagePdf": function () {
            extractPagePdf(settings.number || 0, settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.deletePagePdf": function () {
            deletePagePdf(settings.number || 0, settings.folder || "", settings.name || "");
        },
        "documentManager.incomingDocs.selectDocType": function (control) {
            selectDocType(Number(control.dataset.index));
        },
        "documentManager.incomingDocs.choosePatient": function (control) {
            choosePatient(control.dataset.demographicNo || "", control.dataset.label || "",
                control.dataset.mrpNo || "", control.dataset.mrpName || "");
        },
        "documentManager.incomingDocs.loadMaster": loadMaster,
        "documentManager.incomingDocs.loadApptHistory": loadApptHistory,
        "documentManager.incomingDocs.createNewDemographic": function () {
            popupPage(700, 960, settings.contextPath + "/demographic/ViewDemographicAddARecordHtm");
        },
        "documentManager.incomingDocs.addMRP": addMRP,
        "documentManager.incomingDocs.addFlagProvider": function (control) {
            addflagprovider(control.dataset.firstName || "", control.dataset.lastName || "",
                control.dataset.providerNo || "");
        }
    });
}());
