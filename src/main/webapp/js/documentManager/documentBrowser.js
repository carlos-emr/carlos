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
 * Modifications by CARLOS Contributors, 2026: derived from documentBrowser.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    "use strict";

    var docid = "0";
    var settings = {};

    function displayForm() {
        return document.DisplayDoc;
    }

    function popup(vheight, vwidth, varpage) {
        var page = "" + varpage;
        var windowprops = "height=" + vheight + ",width=" + vwidth
            + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
        var opened = window.open(page, "popup1", windowprops);
        if (opened != null) {
            if (opened.opener == null) {
                opened.opener = self;
            }
            opened.focus();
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

    function buildPreviewIframe(src, attrs) {
        var iframe = document.createElement("iframe");
        iframe.src = src;
        if (attrs.width !== undefined) {
            iframe.width = String(attrs.width);
        }
        if (attrs.height !== undefined) {
            iframe.height = String(attrs.height);
        }
        if (attrs.style !== undefined) {
            iframe.setAttribute("style", attrs.style);
        }
        if (attrs.title !== undefined) {
            iframe.title = attrs.title;
        }
        return iframe;
    }

    function showPageImg(curdocid) {
        var height = getHeight() > 750 ? getHeight() - 50 : 700;
        var width = getWidth() > 1250 ? getWidth() - 650 : 600;
        var docdisp = document.getElementById("docdisp");
        var docextrainfo = document.getElementById("docextrainfo");
        if (curdocid !== "0") {
            var encodedId = encodeURIComponent(curdocid);
            var url2 = settings.contextPath + "/documentManager/ManageDocumentDisplay?doc_no=" + encodedId;
            docdisp.replaceChildren(buildPreviewIframe(url2, {
                width: width,
                height: height,
                title: "Document preview"
            }));
            var url4 = settings.contextPath + "/documentManager/ManageDocumentViewInformation?doc_no=" + encodedId;
            docextrainfo.replaceChildren(buildPreviewIframe(url4, {
                style: "height:250px;width:100%;border:0;",
                title: "Document details"
            }));
        } else {
            docdisp.replaceChildren();
            docextrainfo.replaceChildren();
        }
    }

    function showPageCombineImg(doclist) {
        var height = getHeight() > 750 ? getHeight() - 50 : 700;
        var width = getWidth() > 1250 ? getWidth() - 650 : 600;
        var url2 = settings.contextPath + "/documentManager/combinePDFs?ContentDisposition=inline" + doclist;
        document.getElementById("docdisp").replaceChildren(buildPreviewIframe(url2, {
            style: "width:" + width + "px;height:" + height + "px;border:0;",
            title: "Document preview"
        }));
        document.getElementById("docextrainfo").replaceChildren();
    }

    function getSelected(opt) {
        var selected = [];
        for (var intLoop = 0; intLoop < opt.length; intLoop++) {
            if (opt[intLoop].selected) {
                selected.push({
                    value: opt[intLoop].value,
                    title: opt[intLoop].title,
                    index: intLoop
                });
            }
        }
        return selected;
    }

    function setdefaultdoc() {
        var doclistObj = document.getElementById("doclist");
        if (!doclistObj) {
            return;
        }
        if (doclistObj.length >= 1) {
            doclistObj.selectedIndex = 0;
            doclistObj.focus();
            getDoc();
            doclistObj.focus();
        } else if (doclistObj.length === 0) {
            var buttons = document.getElementById("docbuttons");
            if (buttons) {
                buttons.style.visibility = "hidden";
            }
        }
    }

    function getDoc() {
        var th = document.getElementById("doclist");
        var selected = getSelected(th);
        var divRef = document.getElementById("docbuttons");
        if (selected.length === 0) {
            divRef.style.visibility = "hidden";
            docid = "0";
            showPageImg(docid);
            return;
        }
        if (selected.length >= 2) {
            divRef.style.visibility = "hidden";
            var docList = "";
            var combinePdf = true;
            for (var k = 0; k < selected.length; k++) {
                var docnoindexend = selected[k].value.indexOf("-");
                var docno = selected[k].value.substring(0, docnoindexend);
                var doctype = selected[k].value.substring(docnoindexend + 1, selected[k].value.length);
                if (doctype === "text/html") {
                    combinePdf = false;
                }
                docList = docList + "&docNo=" + encodeURIComponent(docno);
            }
            if (combinePdf) {
                showPageCombineImg(docList);
            } else {
                alert(settings.msgOnlyPdf || "");
                setdefaultdoc();
            }
            return;
        }
        var docidindexend = selected[0].value.indexOf("-");
        docid = selected[0].value.substring(0, docidindexend);
        var singleType = selected[0].value.substring(docidindexend + 1, selected[0].value.length);
        showPageImg(docid);
        divRef.style.visibility = "visible";
        var refile = document.getElementById("refilebutton");
        if (refile) {
            refile.style.visibility = singleType === "text/html" ? "hidden" : "visible";
        }
    }

    function reLoadDoc() {
        var form = displayForm();
        form.viewstatus.value = form.selviewstatus.options[form.selviewstatus.selectedIndex].value;
        form.sortorder.value = form.selsortorder.options[form.selsortorder.selectedIndex].value;
        form.submit();
    }

    function loadView(viewstr) {
        var form = displayForm();
        form.winwidth.value = getWidth();
        form.winheight.value = getHeight();
        form.view.value = viewstr;
        form.viewstatus.value = form.selviewstatus.options[form.selviewstatus.selectedIndex].value;
        form.submit();
    }

    function submitAction(actionPath, idField) {
        var form = displayForm();
        form.action = settings.contextPath + actionPath;
        form[idField].value = docid;
        form.viewstatus.value = form.selviewstatus.options[form.selviewstatus.selectedIndex].value;
        form.submit();
    }

    function setQueue() {
        var queueList = document.getElementById("queueList");
        displayForm().queueId.value = queueList.options[queueList.selectedIndex].value;
    }

    function addTickler() {
        var url = settings.contextPath + "/tickler/ForwardDemographicTickler?docType=DOC&docId="
            + encodeURIComponent(docid) + "&demographic_no=" + encodeURIComponent(settings.demographicId || "");
        popup(450, 600, url);
    }

    function docEdit() {
        var th = document.getElementById("doclist");
        var selected = getSelected(th);
        if (selected.length === 0) {
            return;
        }
        var docidindexend = selected[0].value.indexOf("-");
        docid = selected[0].value.substring(0, docidindexend);
        var doctype = selected[0].value.substring(docidindexend + 1, selected[0].value.length);
        var path = doctype === "text/html" ? "/documentManager/ViewAddEditHtml" : "/documentManager/ViewEditDocument";
        var height = doctype === "text/html" ? 450 : 350;
        var width = doctype === "text/html" ? 600 : 500;
        var url = settings.contextPath + path + "?editDocumentNo=" + encodeURIComponent(docid)
            + "&function=" + encodeURIComponent(settings.module || "")
            + "&functionid=" + encodeURIComponent(settings.demographicId || "");
        popup(height, width, url);
    }

    carlosPage.start("documentManager.documentBrowser", function (form) {
        settings = {
            contextPath: form.dataset.contextPath || "",
            module: form.dataset.module || "",
            demographicId: form.dataset.demographicId || "",
            msgOnlyPdf: form.dataset.msgOnlyPdf || ""
        };
        window.moveTo(0, 0);
        var winWidth = form.dataset.winWidth;
        var winHeight = form.dataset.winHeight;
        window.innerWidth = winWidth ? Number(winWidth) : screen.availWidth * 0.9;
        window.innerHeight = winHeight ? Number(winHeight) : screen.availHeight * 0.9;
        setdefaultdoc();
    });

    carlosPage.on("change", {
        "documentManager.documentBrowser.reload": reLoadDoc,
        "documentManager.documentBrowser.selectDoc": getDoc,
        "documentManager.documentBrowser.setQueue": setQueue
    });

    carlosPage.on("click", {
        "documentManager.documentBrowser.loadView": function (control, event) {
            event.preventDefault();
            loadView(control.dataset.view || "all");
        },
        "documentManager.documentBrowser.addTickler": addTickler,
        "documentManager.documentBrowser.edit": docEdit,
        "documentManager.documentBrowser.delete": function () {
            submitAction("/documentManager/DocumentDelete", "delDocumentNo");
        },
        "documentManager.documentBrowser.undelete": function () {
            submitAction("/documentManager/DocumentUndelete", "undelDocumentNo");
        },
        "documentManager.documentBrowser.refile": function () {
            submitAction("/documentManager/DocumentRefile", "refileDocumentNo");
        }
    });
}());
