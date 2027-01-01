/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let contextPath = '';
    let noteBrowserPatient = '';
    let noteBrowserChartContext = '';
    let docModule = 'demographic';
    let deleteDocumentPrompt = '';
    let pdfOnlyMessage = 'Only PDFs can be combined.';
    let docid = '0';

    function noteBrowserActionUrl(address, encList) {
        return contextPath + address
            + '?demographicNo=' + encodeURIComponent(noteBrowserPatient)
            + (noteBrowserChartContext ? '&chartContext=' + encodeURIComponent(noteBrowserChartContext) : '')
            + encList + '&printCPP=false&printRx=false';
    }

    function popup(vheight, vwidth, varpage) {
        const page = '' + varpage;
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const win = window.open(page, 'popup1', windowprops);
        if (win != null) {
            if (win.opener == null) {
                win.opener = window.self;
            }
            win.focus();
        }
    }

    // casemgmt/ViewNoteBrowser is a GET/HEAD-only view gate (ChartWindowController answers 405
    // to anything else), so the view/status/sort filters re-open the page with a GET built
    // from the filter fields only. Submitting the DisplayDoc form would POST, and its
    // CSRFGuard token must never be copied into a GET URL. The form itself stays POST for
    // the addresses that delete, undelete and refile.
    function reloadNoteBrowser() {
        const form = document.DisplayDoc;
        const params = new URLSearchParams();
        params.set('demographic_no', form.demographic_no.value);
        params.set('view', form.view.value);
        params.set('viewstatus', form.viewstatus.value);
        params.set('sortorder', form.sortorder.value);
        if (noteBrowserChartContext) params.set('chartContext', noteBrowserChartContext);
        window.location.href = contextPath + '/casemgmt/ViewNoteBrowser?' + params.toString();
    }

    function ReLoadDoc() {
        document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
        document.DisplayDoc.sortorder.value = document.DisplayDoc.selsortorder.options[document.DisplayDoc.selsortorder.selectedIndex].value;
        reloadNoteBrowser();
    }

    function LoadView(viewstr) {
        document.DisplayDoc.view.value = viewstr;
        document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
        reloadNoteBrowser();
    }

    function DeleteDoc() {
        const selected = getSelected(document.getElementById('doclist'));
        if (selected.length !== 1 || !window.confirm(deleteDocumentPrompt.replace('{0}', () => selected[0].title))) {
            return;
        }
        document.DisplayDoc.action = contextPath + '/casemgmt/NoteBrowserDocumentDelete';
        document.DisplayDoc.delDocumentNo.value = docid;
        document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
        document.DisplayDoc.submit();
    }

    function UnDeleteDoc() {
        document.DisplayDoc.action = contextPath + '/casemgmt/NoteBrowserDocumentUndelete';
        document.DisplayDoc.undelDocumentNo.value = docid;
        document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
        document.DisplayDoc.submit();
    }

    function RefileDoc() {
        document.DisplayDoc.action = contextPath + '/casemgmt/NoteBrowserDocumentRefile';
        document.DisplayDoc.refileDocumentNo.value = docid;
        document.DisplayDoc.viewstatus.value = document.DisplayDoc.selviewstatus.options[document.DisplayDoc.selviewstatus.selectedIndex].value;
        document.DisplayDoc.submit();
    }

    function setQueue() {
        const list = document.getElementById('queueList');
        document.DisplayDoc.queueId.value = list.options[list.selectedIndex].value;
    }

    function getWidth() {
        if (typeof window.innerWidth === 'number') {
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
        if (typeof window.innerHeight === 'number') {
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
        const iframe = document.createElement('iframe');
        iframe.src = src;
        if (attrs.width !== undefined) iframe.width = String(attrs.width);
        if (attrs.height !== undefined) iframe.height = String(attrs.height);
        if (attrs.style !== undefined) iframe.setAttribute('style', attrs.style);
        if (attrs.title !== undefined) iframe.title = attrs.title;
        return iframe;
    }

    function showPageImg(curdocid) {
        const docdisp = document.getElementById('docdisp');
        const docextrainfo = document.getElementById('docextrainfo');
        const docinfo = document.getElementById('docinfo');
        if (curdocid !== '0') {
            const encodedId = encodeURIComponent(curdocid);
            const url2 = contextPath + '/documentManager/ManageDocumentDisplay?doc_no=' + encodedId;
            docdisp.replaceChildren(buildPreviewIframe(url2, {
                width: getWidth() - 40,
                height: getHeight() - 50,
                title: 'Document preview'
            }));

            const url4 = contextPath + '/documentManager/ManageDocumentViewDescription?doc_no=' + encodedId;
            docextrainfo.replaceChildren(buildPreviewIframe(url4, {
                style: 'height:250px;width:100%;border:0;',
                title: 'Document details'
            }));

            const url5 = contextPath + '/documentManager/ManageDocumentViewAnnotations?doc_no=' + encodedId;
            docinfo.replaceChildren(buildPreviewIframe(url5, {
                style: 'height:100px;width:100%;border:0;',
                title: 'Document annotations, acknowledgements and ticklers'
            }));

            document.getElementById('printnotesbutton').style.visibility = 'hidden';
        } else {
            docdisp.replaceChildren();
            docinfo.replaceChildren();
            docextrainfo.replaceChildren();
        }
    }

    function showPageCombineImg(doclist) {
        const url2 = contextPath + '/documentManager/combinePDFs?ContentDisposition=inline' + doclist;
        document.getElementById('docdisp').replaceChildren(buildPreviewIframe(url2, {
            style: 'width:' + (getWidth() - 40) + 'px;height:' + (getHeight() - 50) + 'px;border:0;',
            title: 'Document preview'
        }));
        document.getElementById('docinfo').replaceChildren();
        document.getElementById('docextrainfo').replaceChildren();
        document.getElementById('printnotesbutton').style.visibility = 'hidden';
    }

    function showEncounter(encList) {
        const url2 = noteBrowserActionUrl('/CaseManagementEntryDisplayNotes', encList);
        const iframe = document.createElement('iframe');
        iframe.src = url2;
        iframe.width = getWidth() - 40;
        iframe.height = getHeight() - 300;
        iframe.addEventListener('load', () => {
            if (document.activeElement && document.activeElement.tagName === 'IFRAME') {
                const encListEl = document.getElementById('encounterlist');
                if (encListEl) {
                    encListEl.focus();
                }
            }
        });
        document.getElementById('docdisp').replaceChildren(iframe);
        document.getElementById('docinfo').replaceChildren();
        document.getElementById('docextrainfo').replaceChildren();
        document.getElementById('printnotesbutton').style.visibility = 'visible';
    }

    function getSelected(opt) {
        const selected = [];
        for (let intLoop = 0; intLoop < opt.length; intLoop++) {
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

    function getDoc() {
        const th = document.getElementById('doclist');
        const selected = getSelected(th);

        if (selected.length === 0) {
            document.getElementById('docbuttons').style.visibility = 'hidden';
            docid = '0';
            showPageImg(docid);
        } else {
            document.getElementById('encounterlist').selectedIndex = -1;
        }
        if (selected.length >= 2) {
            document.getElementById('docbuttons').style.visibility = 'hidden';
            let docList = '';
            let combinePdf = true;
            for (let k = 0; k < selected.length; k++) {
                const docnoindexend = selected[k].value.indexOf('-');
                const docno = selected[k].value.substring(0, docnoindexend);
                const doctype = selected[k].value.substring(docnoindexend + 1);
                if (doctype === 'text/html') combinePdf = false;
                docList = docList + '&docNo=' + encodeURIComponent(docno);
            }
            if (combinePdf) {
                showPageCombineImg(docList);
            } else {
                window.alert(pdfOnlyMessage);
                setdefaultdoc();
            }
        } else if (selected.length === 1) {
            const docidindexend = selected[0].value.indexOf('-');
            docid = selected[0].value.substring(0, docidindexend);
            const doctype = selected[0].value.substring(docidindexend + 1);
            showPageImg(docid);
            document.getElementById('docbuttons').style.visibility = 'visible';
            // The Refile control is only rendered in the published view; the deleted view
            // offers Undelete instead, so there may be nothing to show or hide.
            const refile = document.getElementById('refilebutton');
            if (refile) {
                refile.style.visibility = (doctype === 'text/html') ? 'hidden' : 'visible';
            }
        }
    }

    function setdefaultencounter() {
        const enclistObj = document.getElementById('encounterlist');
        if (enclistObj.length >= 1) {
            enclistObj.selectedIndex = 0;
            enclistObj.focus();
            getEncounter();
            enclistObj.focus();
        }
    }

    function setdefaultdoc() {
        const doclistObj = document.getElementById('doclist');
        if (doclistObj.length >= 1) {
            doclistObj.selectedIndex = 0;
            doclistObj.focus();
            getDoc();
            doclistObj.focus();
        } else if (doclistObj.length === 0) {
            document.getElementById('docbuttons').style.visibility = 'hidden';
        }
    }

    function getEncounter() {
        const th = document.getElementById('encounterlist');
        const selected = getSelected(th);
        let encList = '';
        if (selected.length >= 1) {
            document.getElementById('doclist').selectedIndex = -1;
            getDoc();
            for (let k = 0; k < selected.length; k++) {
                if (encList === '') {
                    encList = '&notes2print=' + selected[k].value;
                } else {
                    encList = encList + ',' + selected[k].value;
                }
            }
        }
        showEncounter(encList);
    }

    function PrintEncounter() {
        const th = document.getElementById('encounterlist');
        const selected = getSelected(th);
        let encList = '';
        if (selected.length >= 1) {
            document.getElementById('doclist').selectedIndex = -1;
            getDoc();
            for (let k = 0; k < selected.length; k++) {
                if (encList === '') {
                    encList = '&notes2print=' + selected[k].value;
                } else {
                    encList = encList + ',' + selected[k].value;
                }
            }
            popup(700, 960, noteBrowserActionUrl('/CaseManagementEntryPrint', encList));
        }
    }

    function AddTickler() {
        popup(450, 600, contextPath + '/tickler/ForwardDemographicTickler?docType=DOC&docId='
            + encodeURIComponent(docid) + '&demographic_no=' + encodeURIComponent(noteBrowserPatient));
    }

    function DocEdit() {
        const selected = getSelected(document.getElementById('doclist'));
        if (selected.length === 0) return;
        const docidindexend = selected[0].value.indexOf('-');
        docid = selected[0].value.substring(0, docidindexend);
        const doctype = selected[0].value.substring(docidindexend + 1);
        const encodedPatient = encodeURIComponent(noteBrowserPatient);
        if (doctype === 'text/html') {
            popup(450, 600, contextPath + '/documentManager/ViewAddEditHtml?editDocumentNo='
                + encodeURIComponent(docid) + '&function=' + encodeURIComponent(docModule)
                + '&functionid=' + encodedPatient);
        } else {
            popup(350, 500, contextPath + '/documentManager/ViewEditDocument?editDocumentNo='
                + encodeURIComponent(docid) + '&function=' + encodeURIComponent(docModule)
                + '&functionid=' + encodedPatient);
        }
    }

    carlosPage.start('casemgmt.noteBrowser', (root) => {
        contextPath = root.dataset.contextPath || '';
        noteBrowserPatient = root.dataset.patient || '';
        noteBrowserChartContext = root.dataset.chartContext || '';
        docModule = root.dataset.module || 'demographic';
        deleteDocumentPrompt = root.dataset.deletePrompt || '';
        pdfOnlyMessage = root.dataset.pdfOnlyMsg || 'Only PDFs can be combined.';

        const params = new URLSearchParams(window.location.search);
        if (params.get('FirstTime') === '1') {
            window.resizeTo(screen.width - 1045, screen.height - 40);
            window.moveTo(1045, 0);
        }
        setdefaultencounter();
    });

    carlosPage.on('change', {
        'casemgmt.noteBrowser.reload': () => ReLoadDoc(),
        'casemgmt.noteBrowser.queue': () => setQueue(),
        'casemgmt.noteBrowser.doc': () => getDoc(),
        'casemgmt.noteBrowser.encounter': () => getEncounter()
    });

    carlosPage.on('click', {
        'casemgmt.noteBrowser.loadView': (control, event) => {
            event.preventDefault();
            LoadView(control.dataset.view || 'all');
        },
        'casemgmt.noteBrowser.addTickler': () => AddTickler(),
        'casemgmt.noteBrowser.editDoc': () => DocEdit(),
        'casemgmt.noteBrowser.deleteDoc': () => DeleteDoc(),
        'casemgmt.noteBrowser.refileDoc': () => RefileDoc(),
        'casemgmt.noteBrowser.undeleteDoc': () => UnDeleteDoc(),
        'casemgmt.noteBrowser.printEncounter': () => PrintEncounter()
    });
}());
