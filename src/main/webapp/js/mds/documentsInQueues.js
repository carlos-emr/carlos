/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Derived from WEB-INF/jsp/oscarMDS/documentsInQueues.jsp.
 */
(function () {
    'use strict';

    let contextpath = '';
    let documentLabel = 'Documents';
    let hl7Label = 'HL7';
    let nowChildId = '';
    let nowDocLabIds = [];
    let nowMultiple = 1;
    let queueID = null;
    let currentBold = '';
    let total_rows = [];
    let current_category = [];
    let current_rows = [];
    let current_numberofpages = 0;
    const number_of_row_per_page = 20;

    window.current_first_doclab = 0;
    window.typeDocLab = {};
    window.docType = {};
    window.patientDocs = {};
    window.patientIdNames = {};
    window.docStatus = {};
    window.normals = [];
    window.abnormals = [];
    window.patientIds = [];
    window.queueDocNos = {};
    window.providerNo = '';
    window.searchProviderNo = '';
    window.types = ['DOC'];

    function byId(id) {
        return document.getElementById(id);
    }

    function showEl(idOrEl) {
        const el = typeof idOrEl === 'string' ? byId(idOrEl) : idOrEl;
        if (el && el.style) {
            el.style.display = '';
        }
    }

    function hideEl(idOrEl) {
        const el = typeof idOrEl === 'string' ? byId(idOrEl) : idOrEl;
        if (el && el.style) {
            el.style.display = 'none';
        }
    }

    function removeLink(docType, docId, provNo, e) {
        return window.CarlosDocumentMetadata.unlink(docType, docId, provNo, e, () => {
            refreshView();
        });
    }

    function handleDocSave(docid, action) {
        const url = contextpath + '/documentManager/InboxManageDocumentPatient';
        carlosPage.send(url, {docId: docid})
            .then((response) => response.json())
            .then((json) => {
                if (json == null) {
                    return;
                }
                if (json.isLinkedToDemographic) {
                    if (action === 'addTickler' && json.demoId != null && String(json.demoId).length > 0) {
                        popupStart(450, 600, contextpath + '/tickler/ForwardDemographicTickler?docType=DOC&docId='
                            + encodeURIComponent(docid) + '&demographic_no=' + encodeURIComponent(json.demoId), 'tickler');
                    }
                } else {
                    window.alert('Make sure demographic is linked and document changes saved!');
                }
            })
            .catch(() => {
                window.alert('Make sure demographic is linked and document changes saved!');
            });
    }

    function renderCalendar(id, inputFieldId) {
        window.Calendar.setup({inputField: inputFieldId, ifFormat: '%Y-%m-%d', showsTime: false, button: id});
    }

    function removeReport() {
        return true;
    }

    function refreshView() {
        resetCurrentFirstDocLab();
        showDocInQueue(queueID);
    }

    function refreshAndFile(docId) {
        forceFileDoc(docId);
    }

    function addDocToList(provNo, provName, docId) {
        const bdoc = document.createElement('button');
        bdoc.type = 'button';
        bdoc.className = 'link-button';
        bdoc.style.cursor = 'pointer';
        bdoc.appendChild(document.createTextNode(' -remove- '));
        bdoc.addEventListener('click', () => {
            if (typeof window.removeProv === 'function') {
                window.removeProv(bdoc);
            }
        });
        const adoc = document.createElement('div');
        adoc.appendChild(document.createTextNode(provName));
        const idoc = document.createElement('input');
        idoc.setAttribute('type', 'hidden');
        idoc.setAttribute('name', 'flagproviders');
        idoc.setAttribute('value', provNo);
        adoc.appendChild(idoc);
        adoc.appendChild(bdoc);
        const providerList = byId('providerList' + docId);
        if (providerList) {
            providerList.appendChild(adoc);
        }
    }

    function getWidth() {
        if (typeof window.innerWidth === 'number') {
            return window.innerWidth;
        }
        if (document.documentElement && document.documentElement.clientWidth) {
            return document.documentElement.clientWidth;
        }
        return document.body ? document.body.clientWidth : 0;
    }

    function getHeight() {
        if (typeof window.innerHeight === 'number') {
            return window.innerHeight;
        }
        if (document.documentElement && document.documentElement.clientHeight) {
            return document.documentElement.clientHeight;
        }
        return document.body ? document.body.clientHeight : 0;
    }

    function showPDF(docid, cp) {
        const height = getHeight() > 750 ? getHeight() - 50 : 700;
        const width = getWidth() > 1350 ? getWidth() - 650 : 700;
        const url = cp + '/documentManager/ManageDocumentDisplay?doc_no=' + encodeURIComponent(docid)
            + '&rand=' + Math.random() + '#view=fitV&page=1';
        const pdfContainer = byId('docDispPDF_' + docid);
        if (!pdfContainer) {
            return;
        }
        while (pdfContainer.firstChild) {
            pdfContainer.removeChild(pdfContainer.firstChild);
        }
        const pdfFrame = document.createElement('iframe');
        pdfFrame.setAttribute('width', String(width));
        pdfFrame.setAttribute('height', String(height));
        pdfFrame.setAttribute('title', 'Document preview');
        pdfFrame.style.border = '0';
        pdfFrame.setAttribute('src', url);
        pdfFrame.setAttribute('id', 'docPDF_' + docid);
        pdfContainer.appendChild(pdfFrame);
    }

    function removeFirstPage(id) {
        return window.quickDocumentMutation(id, 'removeFirstPage');
    }

    function rotate180(id) {
        return window.quickDocumentMutation(id, 'rotate180');
    }

    function rotate90(id) {
        return window.quickDocumentMutation(id, 'rotate90');
    }

    function split(id, demoName) {
        const loc = contextpath + '/oscarMDS/ViewSplit?document=' + encodeURIComponent(id)
            + '&queueID=' + encodeURIComponent(queueID)
            + '&demoName=' + encodeURIComponent(demoName);
        popupStart(1400, 1400, loc, 'Splitter');
    }

    function showDocInQueue(qid) {
        const docsDiv = byId('docs');
        while (docsDiv.firstChild) {
            docsDiv.removeChild(docsDiv.firstChild);
        }
        const docs = window.queueDocNos[qid] || [];
        nowChildId = 'docs';
        nowMultiple = 1;
        nowDocLabIds = [];
        for (let i = 0; i < docs.length; i++) {
            const docid = String(docs[i]);
            const placeholder = document.createElement('div');
            placeholder.setAttribute('id', 'docPlaceholder_' + docid.replace(/ /g, ''));
            docsDiv.appendChild(placeholder);
            nowDocLabIds.push(docid);
        }
        nowDocLabIds.reverse();
        queueID = qid;
        window.queueID = qid;
        showFirstTime();
    }

    function updateLabDemoStatus(labno) {
        const table = byId('DemoTable' + labno);
        if (table) {
            table.style.backgroundColor = '#FFF';
        }
    }

    function getDocLabFromCat(cat) {
        return cat.length > 0 ? window.typeDocLab[cat] : undefined;
    }

    function removeIdFromDocStatus(doclabid) {
        delete window.docStatus[doclabid];
    }

    function removeIdFromDocType(doclabid) {
        if (doclabid != null) {
            delete window.docType[doclabid];
        }
    }

    function removeIdFromTypeDocLab(doclabid) {
        for (let j = 0; j < window.types.length; j++) {
            const cat = window.types[j];
            const list = window.typeDocLab[cat];
            if (list != null) {
                if (list.length > 0) {
                    const idx = list.indexOf(doclabid);
                    if (idx !== -1) {
                        list.splice(idx, 1);
                        window.typeDocLab[cat] = list;
                    }
                } else {
                    delete window.typeDocLab[cat];
                }
            }
        }
    }

    function removeNormal(doclabid) {
        const index = window.normals.indexOf(doclabid);
        if (index !== -1) {
            window.normals.splice(index, 1);
        }
    }

    function removeAbnormal(doclabid) {
        const index = window.abnormals.indexOf(doclabid);
        if (index !== -1) {
            window.abnormals.splice(index, 1);
        }
    }

    function removePatientId(pid) {
        if (pid) {
            const idx = window.patientIds.indexOf(pid);
            if (idx !== -1) {
                window.patientIds.splice(idx, 1);
            }
        }
    }

    function removeEmptyPairFromPatientDocs() {
        const notUsedPid = [];
        for (let i = 0; i < window.patientIds.length; i++) {
            const pid = window.patientIds[i];
            const list = window.patientDocs[pid];
            if (!list) {
                notUsedPid.push(pid);
            } else if (list.length === 0) {
                delete window.patientDocs[pid];
            }
        }
        for (let i = 0; i < notUsedPid.length; i++) {
            removePatientId(notUsedPid[i]);
        }
    }

    function removeIdFromPatientDocs(doclabid) {
        for (let i = 0; i < window.patientIds.length; i++) {
            const pid = window.patientIds[i];
            const list = window.patientDocs[pid];
            if (list && list.length > 0) {
                const idx = list.indexOf(doclabid);
                if (idx !== -1) {
                    list.splice(idx, 1);
                    window.patientDocs[pid] = list;
                }
            } else {
                delete window.patientDocs[pid];
            }
        }
    }

    function addIdToPatient(did, pid) {
        const list = window.patientDocs[pid];
        if (list != null) {
            list.push(did);
            window.patientDocs[pid] = list;
        } else {
            window.patientDocs[pid] = [did];
        }
    }

    function addPatientId(pid) {
        window.patientIds.push(pid);
    }

    function addPatientIdName(pid, name) {
        const existing = window.patientIdNames[pid];
        if (existing || existing == null) {
            window.patientIdNames[pid] = name;
        }
    }

    function sendMRP(ele) {
        const doclabid = ele.id.split('_')[1];
        const demoId = byId('demofind' + doclabid).value;
        if (demoId === '-1') {
            window.alert('Please enter a valid demographic');
            ele.checked = false;
            return;
        }
        if (!window.confirm('Send to Most Responsible Provider?')) {
            ele.checked = false;
            return;
        }
        const type = checkType(doclabid);
        carlosPage.send(contextpath + '/oscarMDS/SendMRP', {
            demoId: demoId,
            docLabType: type,
            docLabId: doclabid
        }).then(() => {
            ele.disabled = true;
            hideEl('mrp_fail_' + doclabid);
        }).catch(() => {
            ele.checked = false;
            showEl('mrp_fail_' + doclabid);
        });
    }

    function hideTopBtn() {
        hideEl('topFRBtn');
        if (byId('topFBtn') && byId('topFileBtn')) {
            hideEl('topFBtn');
            hideEl('topFileBtn');
        }
    }

    function showTopBtn() {
        showEl('topFRBtn');
        if (byId('topFBtn') && byId('topFileBtn')) {
            showEl('topFBtn');
            showEl('topFileBtn');
        }
    }

    function changeView() {
        const cbIds = ['documentCB', 'hl7CB', 'normalCB', 'abnormalCB', 'notAssignedDocCB',
            'documentCB2', 'hl7CB2', 'normalCB2', 'abnormalCB2', 'notAssignedDocCB2'];
        const scrollNumber = byId('scrollNumber1');
        const showingList = scrollNumber && scrollNumber.style.display === 'none';
        if (showingList) {
            showEl('scrollNumber1');
            hideEl('readerViewTable');
            cbIds.forEach(showEl);
            Array.from(document.getElementsByName('cbText')).forEach(showEl);
            showTopBtn();
        } else {
            hideEl('scrollNumber1');
            showEl('readerViewTable');
            cbIds.forEach(hideEl);
            Array.from(document.getElementsByName('cbText')).forEach(hideEl);
            hideTopBtn();
        }
    }

    function popupMsg(width, height, docid) {
        const dn = byId('demofind' + docid).value;
        const saved = byId('saved' + docid).value;
        let proceed = true;
        if (dn === '-1' || saved === 'false') {
            proceed = window.confirm('Document is not linked with a patient, do you still want to Msg?');
        }
        if (proceed) {
            window.popup(width, height, contextpath + '/messenger/SendDemoMessage?demographic_no=' + encodeURIComponent(dn), 'msg');
        }
    }

    function popupTickler(width, height, docid) {
        const dn = byId('demofind' + docid).value;
        const saved = byId('saved' + docid).value;
        if (dn === '-1' || saved === 'false') {
            window.alert('Please link document with a patient');
        } else {
            const url = contextpath + '/tickler/ForwardDemographicTickler?docType=DOC&demographic_no='
                + encodeURIComponent(dn) + '&docId=' + encodeURIComponent(docid);
            window.popup(width, height, url, 'Tickler');
        }
    }

    function popupStart(vheight, vwidth, varpage, windowname) {
        const name = windowname || 'helpwindow';
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        const opened = window.open(varpage, name, windowprops);
        if (opened != null) {
            if (opened.opener == null) {
                opened.opener = window.self;
            }
            opened.focus();
        }
    }

    function reportWindow(page, height, width) {
        const windowprops = (height && width)
            ? 'height=' + height + ', width=' + width + ', location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0'
            : 'height=660, width=960, location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0';
        const opened = window.open(page, 'labreport', windowprops);
        if (opened != null) {
            if (opened.opener == null) {
                opened.opener = window.self;
            }
            opened.focus();
        }
    }

    function isRowShown(rowid) {
        const row = byId(rowid);
        return !(row && row.style.display === 'none');
    }

    function checkAll(formId) {
        const form = byId(formId);
        const val = form.checkA.checked;
        for (let i = 0; i < form.flaggedLabs.length; i++) {
            const rowid = getRowIdFromDocLabId(form.flaggedLabs[i].value);
            if (isRowShown(rowid)) {
                form.flaggedLabs[i].checked = val;
            }
        }
    }

    function wrapUp() {
        const opener = carlosPage.opener();
        if (opener && opener.callRefreshTabAlerts) {
            opener.callRefreshTabAlerts('oscar_new_lab');
            window.setTimeout(() => window.close(), 100);
        } else {
            window.close();
        }
    }

    function isNeedShowMore(wh, sd) {
        if (wh * nowMultiple < sd) {
            nowMultiple++;
            return true;
        }
        return false;
    }

    function showFirstTime() {
        for (let i = 0; i < 5; i++) {
            if (nowDocLabIds.length > 0) {
                const id = String(nowDocLabIds.pop()).replace(' ', '');
                if (id.length > 0) {
                    const ackStatus = getAckStatusFromDocLabId(id);
                    const patientId = getPatientIdFromDocLabId(id);
                    const patientName = getPatientNameFromPatientId(patientId);
                    if (i === 0 && window.current_first_doclab === 0) {
                        window.current_first_doclab = id;
                    }
                    showDocLab(nowChildId, id, window.providerNo, window.searchProviderNo, ackStatus, patientName, queueID);
                }
            }
        }
    }

    function bufferAndShow() {
        const wh = f_clientHeight();
        const sd = f_scrollTop();
        if (!isNeedShowMore(wh, sd)) {
            return;
        }
        for (let i = 0; i < 5; i++) {
            if (nowDocLabIds.length > 0) {
                const id = String(nowDocLabIds.pop()).replace(' ', '');
                if (id.length > 0) {
                    const ackStatus = getAckStatusFromDocLabId(id);
                    const patientId = getPatientIdFromDocLabId(id);
                    const patientName = getPatientNameFromPatientId(patientId);
                    showDocLab(nowChildId, id, window.providerNo, window.searchProviderNo, ackStatus, patientName, queueID);
                }
            }
        }
    }

    function f_clientHeight() {
        return f_filterResults(
            window.innerHeight ? window.innerHeight : 0,
            document.documentElement ? document.documentElement.clientHeight : 0,
            document.body ? document.body.clientHeight : 0
        );
    }

    function f_scrollTop() {
        return f_filterResults(
            window.pageYOffset ? window.pageYOffset : 0,
            document.documentElement ? document.documentElement.scrollTop : 0,
            document.body ? document.body.scrollTop : 0
        );
    }

    function f_filterResults(nWin, nDocel, nBody) {
        let result = nWin ? nWin : 0;
        if (nDocel && (!result || result > nDocel)) {
            result = nDocel;
        }
        return nBody && (!result || result > nBody) ? nBody : result;
    }

    function showDocLab(childId, docNo, provNo, searchProvNo, status, demoName, inQueue) {
        const cleanDocNo = String(docNo).replace(/ /g, '');
        const type = checkType(cleanDocNo);
        let url = '';
        if (type === 'DOC') {
            url = contextpath + '/documentManager/ViewShowDocument';
        } else if (type === 'HL7') {
            url = contextpath + '/lab/CA/ALL/ViewLabDisplayAjax';
        }
        if (!url) {
            return;
        }
        const params = new URLSearchParams({
            segmentID: cleanDocNo,
            providerNo: provNo == null ? '' : String(provNo),
            searchProviderNo: searchProvNo == null ? '' : String(searchProvNo),
            status: status == null ? '' : String(status),
            demoName: demoName == null ? '' : String(demoName)
        });
        if (inQueue) {
            params.set('inQueue', String(inQueue));
        }
        const placeholder = byId('docPlaceholder_' + cleanDocNo);
        const target = placeholder || byId(childId);
        if (!target) {
            return;
        }
        const fullUrl = url + '?' + params.toString();
        if (placeholder) {
            carlosPage.load(placeholder, fullUrl).then(() => {
                focusFirstDocLab();
            }).catch((err) => {
                console.error('Failed to load queued item:', err);
            });
        } else {
            const slot = document.createElement('div');
            target.appendChild(slot);
            carlosPage.load(slot, fullUrl).then(() => {
                focusFirstDocLab();
            }).catch((err) => {
                console.error('Failed to load queued item:', err);
            });
        }
    }

    function createNewElement(parent, child) {
        const newdiv = document.createElement('div');
        newdiv.setAttribute('id', child);
        byId(parent).appendChild(newdiv);
    }

    function clearDocView() {
        const docview = byId('docViews');
        if (docview) {
            docview.textContent = '';
        }
    }

    function showhideSubCat(plusMinus, patientId) {
        if (plusMinus === 'plus') {
            hideEl('plus' + patientId);
            showEl('minus' + patientId);
            showEl('labdoc' + patientId + 'showSublist');
        } else {
            hideEl('minus' + patientId);
            showEl('plus' + patientId);
            hideEl('labdoc' + patientId + 'showSublist');
        }
    }

    function un_bold(ele) {
        if (currentBold !== ele.id) {
            if (byId(currentBold) != null) {
                byId(currentBold).style.fontWeight = '';
            }
            ele.style.fontWeight = 'bold';
            currentBold = ele.id;
        }
    }

    function showPageNumber(page) {
        const totalNoRow = byId('totalNumberRow').value;
        const newStartIndex = number_of_row_per_page * (parseInt(page, 10) - 1);
        let newEndIndex = newStartIndex + 19;
        let isLastPage = false;
        if (newEndIndex > totalNoRow) {
            newEndIndex = totalNoRow;
            isLastPage = true;
        }
        for (let i = 0; i < totalNoRow; i++) {
            if (byId('row' + i) && newStartIndex <= i && i <= newEndIndex) {
                showEl('row' + i);
            } else if (byId('row' + i)) {
                hideEl('row' + i);
            }
        }
        byId('currentPageNum').textContent = page;
        if (Number(page) === 1) {
            hideEl('msgPrevious');
        } else if (Number(page) > 1) {
            showEl('msgPrevious');
        }
        if (isLastPage) {
            hideEl('msgNext');
        } else {
            showEl('msgNext');
        }
    }

    function filterAb_normal(type) {
        const cls = type === 'normal' ? 'NormalRes' : (type === 'abnormal' ? 'AbnormalRes' : null);
        if (!cls) {
            return [];
        }
        const elements = document.getElementsByClassName(cls);
        const result = [];
        for (let i = 0; i < elements.length; i++) {
            if (elements[i].getAttribute('name') !== 'notAssignedDoc') {
                result.push(elements[i]);
            }
        }
        return result;
    }

    function showTypePageNumber(page, type) {
        const numberPerPage = 20;
        const startindex = (parseInt(page, 10) - 1) * numberPerPage;
        let endindex = startindex + numberPerPage - 1;
        let eles;
        if (type === 'D') {
            eles = Array.prototype.slice.call(document.getElementsByClassName('assignedDoc'));
            if (endindex > eles.length - 1) endindex = eles.length - 1;
            for (let i = 0; i < eles.length; i++) {
                eles[i].style.display = (i >= startindex && i <= endindex) ? 'table-row' : 'none';
            }
            Array.prototype.slice.call(document.getElementsByClassName('NormalRes'))
                .concat(Array.prototype.slice.call(document.getElementsByClassName('AbnormalRes')))
                .forEach((el) => { el.style.display = 'none'; });
        } else if (type === 'H') {
            eles = Array.prototype.slice.call(document.getElementsByClassName('NormalRes'))
                .concat(Array.prototype.slice.call(document.getElementsByClassName('AbnormalRes')));
            if (endindex > eles.length - 1) endindex = eles.length - 1;
            for (let i = 0; i < eles.length; i++) {
                eles[i].style.display = (i >= startindex && i <= endindex) ? 'table-row' : 'none';
            }
            Array.prototype.slice.call(document.getElementsByClassName('assignedDoc'))
                .forEach((el) => { el.style.display = 'none'; });
        } else if (type === 'N' || type === 'AB') {
            eles = filterAb_normal(type === 'N' ? 'normal' : 'abnormal');
            if (endindex > eles.length - 1) endindex = eles.length - 1;
            for (let i = 0; i < eles.length; i++) {
                eles[i].style.display = (i >= startindex && i <= endindex) ? 'table-row' : 'none';
            }
            filterAb_normal(type === 'N' ? 'abnormal' : 'normal').forEach((el) => { el.style.display = 'none'; });
        }
    }

    function setTotalRows() {
        const ds = document.getElementsByClassName('assignedDoc');
        const ls = Array.prototype.slice.call(document.getElementsByClassName('NormalRes'))
            .concat(Array.prototype.slice.call(document.getElementsByClassName('AbnormalRes')));
        const nd = document.getElementsByClassName('notAssignedDoc');
        for (let i = 0; i < ds.length; i++) total_rows.push(ds[i].id);
        for (let i = 0; i < ls.length; i++) total_rows.push(ls[i].id);
        for (let i = 0; i < nd.length; i++) total_rows.push(nd[i].id);
        total_rows = sortRowId(uniqueArray(total_rows));
        current_category = [ds, ls, filterAb_normal('normal'), filterAb_normal('abnormal'), nd];
    }

    function checkBox() {
        const checkedArray = [];
        if (byId('documentCB').checked) checkedArray.push('assignedDoc');
        if (byId('hl7CB').checked) checkedArray.push('hl7');
        if (byId('normalCB').checked) checkedArray.push('normal');
        if (byId('abnormalCB').checked) checkedArray.push('abnormal');
        if (byId('notAssignedDocCB').checked) checkedArray.push('notAssignedDoc');
        if (checkedArray.length === 5) {
            let endindex = number_of_row_per_page - 1;
            if (endindex >= total_rows.length) endindex = total_rows.length - 1;
            for (let i = 0; i <= endindex; i++) showEl(total_rows[i]);
            for (let i = endindex + 1; i < total_rows.length; i++) hideEl(total_rows[i]);
            current_numberofpages = Math.ceil(total_rows.length / number_of_row_per_page);
            initializeNavigation();
            const labs = Array.prototype.slice.call(document.getElementsByClassName('NormalRes'))
                .concat(Array.prototype.slice.call(document.getElementsByClassName('AbnormalRes')));
            current_category = [
                document.getElementsByClassName('assignedDoc'),
                labs,
                filterAb_normal('normal'),
                filterAb_normal('abnormal'),
                document.getElementsByClassName('notAssignedDoc')
            ];
        } else {
            const eles = [];
            for (let i = 0; i < checkedArray.length; i++) {
                const type = checkedArray[i];
                if (type === 'assignedDoc') eles.push(document.getElementsByClassName('assignedDoc'));
                else if (type === 'hl7') eles.push(Array.prototype.slice.call(document.getElementsByClassName('NormalRes'))
                    .concat(Array.prototype.slice.call(document.getElementsByClassName('AbnormalRes'))));
                else if (type === 'normal') eles.push(filterAb_normal('normal'));
                else if (type === 'abnormal') eles.push(filterAb_normal('abnormal'));
                else if (type === 'notAssignedDoc') eles.push(document.getElementsByClassName('notAssignedDoc'));
            }
            current_category = eles;
            displayCategoryPage(1);
            initializeNavigation();
        }
    }

    function displayCategoryPage(page) {
        let displayrowids = [];
        for (let p = 0; p < current_category.length; p++) {
            const elements = current_category[p];
            for (let j = 0; j < elements.length; j++) {
                displayrowids.push(elements[j].id);
            }
        }
        displayrowids = sortRowId(uniqueArray(displayrowids));
        current_numberofpages = Math.ceil(displayrowids.length / number_of_row_per_page);
        const startIndex = (parseInt(page, 10) - 1) * number_of_row_per_page;
        let endIndex = startIndex + (number_of_row_per_page - 1);
        if (endIndex > displayrowids.length - 1) endIndex = displayrowids.length - 1;
        current_rows = [];
        for (let i = startIndex; i <= endIndex; i++) {
            if (byId(displayrowids[i])) current_rows.push(displayrowids[i]);
        }
        if (current_rows.length < 20) showEl('blankrow');
        else hideEl('blankrow');
        for (let i = 0; i < total_rows.length; i++) {
            const rowid = total_rows[i];
            if (current_rows.includes(rowid)) showEl(rowid);
            else hideEl(rowid);
        }
    }

    function initializeNavigation() {
        byId('currentPageNum').textContent = '1';
        if (current_numberofpages > 1) {
            showEl('msgNext');
            hideEl('msgPrevious');
        } else {
            hideEl('msgNext');
            hideEl('msgPrevious');
        }
        const pagesContainer = byId('current_individual_pages');
        if (!pagesContainer) {
            return;
        }
        pagesContainer.textContent = '';
        if (current_numberofpages > 1) {
            for (let i = 1; i <= current_numberofpages; i++) {
                const pageIndex = i;
                const pageLink = document.createElement('button');
                pageLink.type = 'button';
                pageLink.className = 'link-button';
                pageLink.style.textDecoration = 'none';
                pageLink.textContent = ' [ ' + pageIndex + ' ] ';
                pageLink.addEventListener('click', () => navigatePage(pageIndex));
                pagesContainer.appendChild(pageLink);
            }
        }
    }

    function sortRowId(ids) {
        return ids.map((id) => parseInt(String(id).replace('row', ''), 10))
            .sort((a, b) => a - b)
            .map((n) => 'row' + n);
    }

    function uniqueArray(items) {
        return Array.from(new Set(items));
    }

    function navigatePage(p) {
        const current = parseInt(byId('currentPageNum').textContent, 10);
        if (p === 'Previous') {
            displayCategoryPage(current - 1);
            byId('currentPageNum').textContent = String(current - 1);
        } else if (p === 'Next') {
            displayCategoryPage(current + 1);
            byId('currentPageNum').textContent = String(current + 1);
        } else if (parseInt(p, 10) > 0) {
            displayCategoryPage(parseInt(p, 10));
            byId('currentPageNum').textContent = String(p);
        }
        changeNavigationBar();
    }

    function changeNavigationBar() {
        const pagenum = parseInt(byId('currentPageNum').textContent, 10);
        if (current_numberofpages === 1) {
            hideEl('msgNext');
            hideEl('msgPrevious');
        } else if (current_numberofpages > 1 && current_numberofpages === pagenum) {
            hideEl('msgNext');
            showEl('msgPrevious');
        } else if (current_numberofpages > 1 && pagenum === 1) {
            showEl('msgNext');
            hideEl('msgPrevious');
        } else if (pagenum < current_numberofpages && pagenum > 1) {
            showEl('msgNext');
            showEl('msgPrevious');
        }
    }

    function syncCB(ele) {
        const pairs = {
            documentCB: 'documentCB2',
            documentCB2: 'documentCB',
            notAssignedDocCB: 'notAssignedDocCB2',
            notAssignedDocCB2: 'notAssignedDocCB',
            hl7CB: 'hl7CB2',
            hl7CB2: 'hl7CB',
            normalCB: 'normalCB2',
            normalCB2: 'normalCB',
            abnormalCB: 'abnormalCB2',
            abnormalCB2: 'abnormalCB'
        };
        const targetId = pairs[ele.id];
        if (targetId && byId(targetId)) {
            byId(targetId).checked = ele.checked;
        }
    }

    function showAb_Normal(abNormal) {
        const ids = abNormal === 'normal' ? window.normals : (abNormal === 'abnormal' ? window.abnormals : []);
        const childId = abNormal === 'normal' ? 'normals' : (abNormal === 'abnormal' ? 'abnormals' : '');
        if (!childId) {
            return;
        }
        clearDocView();
        createNewElement('docViews', childId);
        nowChildId = childId;
        nowMultiple = 1;
        nowDocLabIds = [];
        for (let i = ids.length - 1; i > -1; i--) {
            nowDocLabIds.push(String(ids[i]).replace(/\s/g, ''));
        }
        showFirstTime();
    }

    function showSubType(patientId, subType) {
        const labdocsArr = getLabDocFromPatientId(patientId);
        if (!labdocsArr || labdocsArr.length === 0) {
            return;
        }
        const childId = 'subType' + subType + patientId;
        clearDocView();
        createNewElement('docViews', childId);
        nowChildId = childId;
        nowMultiple = 1;
        nowDocLabIds = [];
        for (let i = labdocsArr.length - 1; i > -1; i--) {
            const labdoc = String(labdocsArr[i]).replace(' ', '');
            if (checkType(labdoc) === subType) {
                nowDocLabIds.push(labdoc);
            }
        }
        showFirstTime();
    }

    function getPatientNameFromPatientId(patientId) {
        const pn = window.patientIdNames[patientId];
        if (pn != null) {
            return pn;
        }
        carlosPage.send(contextpath + '/documentManager/PatientName', {demo_no: patientId})
            .then((response) => response.json())
            .then((json) => {
                if (json != null) {
                    addPatientIdName(patientId, json.demoName);
                    addPatientId(patientId);
                }
            })
            .catch(() => {
                // Name lookup is best-effort.
            });
        return undefined;
    }

    function getAckStatusFromDocLabId(docLabId) {
        return window.docStatus[docLabId];
    }

    function showAllDocLabs() {
        clearDocView();
        const childId = 'showTotalDocLabs';
        createNewElement('docViews', childId);
        nowChildId = childId;
        nowMultiple = 1;
        nowDocLabIds = [];
        for (let i = 0; i < window.patientIds.length; i++) {
            const id = String(window.patientIds[i]);
            if (id.length > 0) {
                const labDocsArr = getLabDocFromPatientId(id);
                if (labDocsArr != null && labDocsArr.length > 0) {
                    for (let j = labDocsArr.length - 1; j > -1; j--) {
                        nowDocLabIds.push(String(labDocsArr[j]).replace(' ', ''));
                    }
                }
            }
        }
        showFirstTime();
    }

    function showCategory(cat) {
        if (cat.length === 0) {
            return;
        }
        const items = getDocLabFromCat(cat);
        if (!items || items.length === 0) {
            return;
        }
        const childId = 'category' + cat;
        clearDocView();
        createNewElement('docViews', childId);
        nowChildId = childId;
        nowMultiple = 1;
        nowDocLabIds = [];
        for (let i = items.length - 1; i > -1; i--) {
            nowDocLabIds.push(String(items[i]).replace(/\s/g, ''));
        }
        showFirstTime();
    }

    function getPatientIdFromDocLabId(docLabId) {
        const notUsedPid = [];
        for (let i = 0; i < window.patientIds.length; i++) {
            const pid = window.patientIds[i];
            const list = window.patientDocs[pid];
            if (!list) {
                notUsedPid.push(pid);
            } else if (list.indexOf(docLabId) > -1) {
                return pid;
            }
        }
        for (let i = 0; i < notUsedPid.length; i++) {
            removePatientId(notUsedPid[i]);
        }
        return undefined;
    }

    function getLabDocFromPatientId(patientId) {
        return window.patientDocs[patientId];
    }

    function showThisPatientDocs(patientId) {
        const labDocsArr = getLabDocFromPatientId(patientId);
        const patientName = getPatientNameFromPatientId(patientId);
        if (patientName != null && patientName.length > 0 && labDocsArr != null && labDocsArr.length > 0) {
            const childId = 'patient' + patientId;
            clearDocView();
            createNewElement('docViews', childId);
            nowChildId = childId;
            nowMultiple = 1;
            nowDocLabIds = [];
            for (let i = labDocsArr.length - 1; i > -1; i--) {
                nowDocLabIds.push(String(labDocsArr[i]).replace(' ', ''));
            }
            showFirstTime();
        }
    }

    function popupConsultation(segmentId) {
        const page = contextpath + '/lab/CA/ALL/ViewLabDisplay?segmentID=' + encodeURIComponent(segmentId);
        const windowprops = 'height=960,width=700,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const opened = window.open(page, 'consultationRequest', windowprops);
        if (opened != null && opened.opener == null) {
            opened.opener = window.self;
        }
    }

    function checkType(docNo) {
        return window.docType[docNo];
    }

    function updateDocLabData(doclabid, inQueue) {
        if (!doclabid) {
            return;
        }
        const cleanId = String(doclabid).replace(/\s/g, '');
        updateSideNav(cleanId, inQueue);
        if (!inQueue) {
            hideRowUsingId(cleanId);
        }
        removeIdFromTypeDocLab(cleanId);
        removeIdFromDocType(cleanId);
        removeIdFromPatientDocs(cleanId);
        removeEmptyPairFromPatientDocs();
        removeIdFromDocStatus(cleanId);
        removeNormal(cleanId);
        removeAbnormal(cleanId);
    }

    function checkAb_normal(doclabid) {
        if (window.normals.indexOf(doclabid) !== -1) {
            return 'normal';
        }
        if (window.abnormals.indexOf(doclabid) !== -1) {
            return 'abnormal';
        }
        return undefined;
    }

    function removeDocFromQueue(docid) {
        let found = false;
        for (const key of Object.keys(window.queueDocNos)) {
            const list = window.queueDocNos[key];
            for (let j = 0; j < list.length; j++) {
                if (list[j] === docid) {
                    list.splice(j, 1);
                    window.queueDocNos[key] = list;
                    found = true;
                    break;
                }
            }
            if (found) {
                break;
            }
        }
    }

    function updateSideNavInQueue(docid) {
        let foundQ = '';
        for (const key of Object.keys(window.queueDocNos)) {
            const list = window.queueDocNos[key];
            for (let j = 0; j < list.length; j++) {
                if (list[j] === docid) {
                    foundQ = key;
                    break;
                }
            }
            if (foundQ === key) {
                break;
            }
        }
        if (foundQ.length > 0 && byId('docNo_' + foundQ)) {
            const n = parseInt(byId('docNo_' + foundQ).textContent, 10);
            if (n > 0) {
                byId('docNo_' + foundQ).textContent = String(n - 1);
            }
        }
    }

    function updateSideNav(doclabid, inqueue) {
        if (inqueue) {
            updateSideNavInQueue(doclabid);
            return;
        }
        let n = parseInt(byId('totalNumDocs').textContent, 10);
        if (n > 0) byId('totalNumDocs').textContent = String(n - 1);
        const type = checkType(doclabid);
        if (type === 'DOC') {
            n = parseInt(byId('totalDocsNum').textContent, 10);
            if (n > 0) byId('totalDocsNum').textContent = String(n - 1);
        } else if (type === 'HL7') {
            n = parseInt(byId('totalHL7Num').textContent, 10);
            if (n > 0) byId('totalHL7Num').textContent = String(n - 1);
        }
        const abNormal = checkAb_normal(doclabid);
        if (abNormal === 'normal') {
            n = parseInt(byId('normalNum').textContent, 10);
            if (n > 0) byId('normalNum').textContent = String(n - 1);
        } else if (abNormal === 'abnormal') {
            n = parseInt(byId('abnormalNum').textContent, 10);
            if (n > 0) byId('abnormalNum').textContent = String(n - 1);
        }
        const patientId = getPatientIdFromDocLabId(doclabid);
        n = parseInt(byId('patientNumDocs' + patientId).textContent, 10);
        if (n > 0) byId('patientNumDocs' + patientId).textContent = String(n - 1);
        if (type === 'DOC') {
            n = parseInt(byId('pDocNum_' + patientId).textContent, 10);
            if (n > 0) byId('pDocNum_' + patientId).textContent = String(n - 1);
        } else if (type === 'HL7') {
            n = parseInt(byId('pLabNum_' + patientId).textContent, 10);
            if (n > 0) byId('pLabNum_' + patientId).textContent = String(n - 1);
        }
    }

    function getRowIdFromDocLabId(doclabid) {
        const seq = window.doclabid_seq || [];
        for (let i = 0; i < seq.length; i++) {
            if (doclabid === seq[i]) {
                return 'row' + i;
            }
        }
        return undefined;
    }

    function hideRowUsingId(doclabid) {
        if (doclabid != null) {
            const rowid = getRowIdFromDocLabId(String(doclabid).replace(' ', ''));
            if (rowid && byId(rowid)) {
                byId(rowid).remove();
            }
        }
    }

    function resetCurrentFirstDocLab() {
        window.current_first_doclab = 0;
    }

    function focusFirstDocLab() {
        if (window.current_first_doclab > 0) {
            const docLab = checkType(window.current_first_doclab);
            if (docLab === 'DOC') {
                const docDesc = byId('docDesc_' + window.current_first_doclab);
                if (docDesc) {
                    docDesc.focus();
                }
            }
        }
    }

    function addDocToPatient(doclabid, patientId, formerPatientId) {
        const cleanId = String(doclabid).replace(/\s/g, '');
        const former = window.patientDocs[formerPatientId || '-1'];
        const index = former ? former.indexOf(cleanId) : -1;
        if (index === -1) {
            return false;
        }
        former.splice(index, 1);
        addIdToPatient(cleanId, patientId);
        return true;
    }

    function normalizePatientNumber(patientId) {
        const patientIdText = String(patientId);
        if (!/^-?\d+$/.test(patientIdText)) {
            throw new Error('Invalid patient id');
        }
        return patientIdText;
    }

    function createNewDocEle(patientId) {
        const safePatientId = normalizePatientNumber(patientId);
        const dt = document.createElement('dt');
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'link-button';
        btn.id = 'patient' + safePatientId + 'docs';
        btn.title = documentLabel;
        btn.addEventListener('click', () => {
            resetCurrentFirstDocLab();
            showSubType(safePatientId, 'DOC');
            un_bold(btn);
        });
        btn.appendChild(document.createTextNode(documentLabel + '('));
        const span = document.createElement('span');
        span.id = 'pDocNum_' + safePatientId;
        span.textContent = '1';
        btn.appendChild(span);
        btn.appendChild(document.createTextNode(')'));
        dt.appendChild(btn);
        return dt;
    }

    function createNewHL7Ele(patientId) {
        const safePatientId = normalizePatientNumber(patientId);
        const dt = document.createElement('dt');
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'link-button';
        btn.id = 'patient' + safePatientId + 'hl7s';
        btn.title = hl7Label;
        btn.addEventListener('click', () => {
            resetCurrentFirstDocLab();
            showSubType(safePatientId, 'HL7');
            un_bold(btn);
        });
        btn.appendChild(document.createTextNode(hl7Label + '('));
        const span = document.createElement('span');
        span.id = 'pLabNum_' + safePatientId;
        span.textContent = '1';
        btn.appendChild(span);
        btn.appendChild(document.createTextNode(')'));
        dt.appendChild(btn);
        return dt;
    }

    function createPatientDocLabEle(patientId, doclabid) {
        const safePatientId = normalizePatientNumber(patientId);
        carlosPage.send(contextpath + '/documentManager/PatientName', {demo_no: safePatientId})
            .then((response) => response.json())
            .then((json) => {
                if (json == null) {
                    return;
                }
                const patientName = String(json.demoName || '');
                addPatientId(safePatientId);
                addPatientIdName(safePatientId, patientName);

                const dt = document.createElement('dt');
                const plusImg = document.createElement('img');
                plusImg.id = 'plus' + safePatientId;
                plusImg.alt = 'plus';
                plusImg.src = contextpath + '/images/plus.png';
                plusImg.addEventListener('click', () => showhideSubCat('plus', safePatientId));

                const minusImg = document.createElement('img');
                minusImg.id = 'minus' + safePatientId;
                minusImg.alt = 'minus';
                minusImg.style.display = 'none';
                minusImg.src = contextpath + '/images/minus.png';
                minusImg.addEventListener('click', () => showhideSubCat('minus', safePatientId));

                const btn = document.createElement('button');
                btn.type = 'button';
                btn.className = 'link-button';
                btn.id = 'patient' + safePatientId + 'all';
                btn.title = patientName;
                btn.addEventListener('click', () => {
                    resetCurrentFirstDocLab();
                    showThisPatientDocs(safePatientId);
                    un_bold(btn);
                });
                btn.appendChild(document.createTextNode(patientName + ' ('));
                const countSpan = document.createElement('span');
                countSpan.id = 'patientNumDocs' + safePatientId;
                countSpan.textContent = '1';
                btn.appendChild(countSpan);
                btn.appendChild(document.createTextNode(')'));

                const dl = document.createElement('dl');
                dl.id = 'labdoc' + safePatientId + 'showSublist';
                dl.style.display = 'none';
                const type = checkType(doclabid);
                if (type === 'DOC') {
                    dl.appendChild(createNewDocEle(safePatientId));
                } else if (type === 'HL7') {
                    dl.appendChild(createNewHL7Ele(safePatientId));
                } else {
                    return;
                }
                dt.append(plusImg, minusImg, btn, dl);
                const container = byId('patientsdoclabs');
                if (container) {
                    container.appendChild(dt);
                }
            })
            .catch(() => {
                // Navigation update is best-effort.
            });
    }

    function updatePatientDocLabNav(num, patientId, formerPatientId) {
        if (!num || !patientId) {
            return false;
        }
        let changed = false;
        const type = checkType(num);
        if (byId('patient' + patientId + 'all')) {
            const sublist = byId('labdoc' + patientId + 'showSublist');
            if (type === 'DOC') {
                if (byId('patient' + patientId + 'docs')) {
                    increaseCount('pDocNum_' + patientId);
                } else if (sublist) {
                    sublist.appendChild(createNewDocEle(patientId));
                }
                changed = true;
            } else if (type === 'HL7') {
                if (byId('patient' + patientId + 'hl7s')) {
                    increaseCount('pLabNum_' + patientId);
                } else if (sublist) {
                    sublist.appendChild(createNewHL7Ele(patientId));
                }
                changed = true;
            }
            if (changed) {
                increaseCount('patientNumDocs' + patientId);
            }
        } else {
            createPatientDocLabEle(patientId, num);
            changed = true;
        }
        if (changed) {
            const former = formerPatientId || '-1';
            decreaseCount('patientNumDocs' + former);
            if (type === 'DOC') {
                decreaseCount('pDocNum_' + former);
            } else if (type === 'HL7') {
                decreaseCount('pLabNum_' + former);
            }
            return true;
        }
        return false;
    }

    function increaseCount(eleId) {
        const el = byId(eleId);
        if (el && el.textContent.length > 0) {
            el.textContent = String(parseInt(el.textContent, 10) + 1);
        }
    }

    function decreaseCount(eleId) {
        const el = byId(eleId);
        if (el && el.textContent.length > 0) {
            const n = parseInt(el.textContent, 10);
            el.textContent = String(n > 0 ? n - 1 : 0);
        }
    }

    function saveNext(docid) {
        updateDocument('forms_' + docid, true);
    }

    function redrawDocument(num) {
        let place = byId('docPlaceholder_' + num);
        if (!place) {
            place = document.createElement('div');
            place.id = 'docPlaceholder_' + num;
            byId('labdoc_' + num).replaceWith(place);
        }
        place.textContent = '';
        showDocLab(nowChildId, num, window.providerNo, window.searchProviderNo, getAckStatusFromDocLabId(num), '', queueID);
    }

    function updateDocument(eleId, isNext) {
        if (!window.checkObservationDate(eleId)) {
            return false;
        }
        return window.CarlosDocumentMetadata.save(eleId, (json, num) => {
            const patientId = json.patientId;
            const filed = byId(eleId).elements.filedPatient;
            if (!isNext && patientId !== null && filed && filed.value !== '0' && filed.value !== String(patientId)) {
                if (addDocToPatient(num, patientId, filed.value)) {
                    updatePatientDocLabNav(num, patientId, filed.value);
                }
                redrawDocument(num);
                return;
            }
            const heading = byId('assignedPId_' + num);
            const patientName = byId('demofindName' + num);
            if (patientId !== null && heading && patientName && patientName.value) {
                heading.textContent = patientName.value;
            }
            if (patientId !== null && addDocToPatient(num, patientId) && updatePatientDocLabNav(num, patientId)) {
                const input = byId('autocompletedemo' + num);
                if (input) {
                    input.disabled = true;
                }
            }
            if (isNext) {
                const row = byId('labdoc_' + num);
                if (row) row.style.display = 'none';
                updateSideNav(num, true);
                removeDocFromQueue(num);
            }
        }, isNext === true);
    }

    function updateStatus(formid, inQueue) {
        if (inQueue !== true) return false;
        const id = formid.split('_')[1];
        if (!id) return false;
        if (byId('demofind' + id).value === '-1' || byId('saved' + id).value !== 'true') {
            window.alert('Document is not assigned and saved to a patient,please file it');
            return false;
        }
        return window.CarlosDocumentMetadata.acknowledge(formid, () => {
            const row = byId('labdoc_' + id);
            if (row) row.style.display = 'none';
            updateDocLabData(id, true);
            removeDocFromQueue(id);
        });
    }

    function fileDoc(docId) {
        const cleanId = String(docId).trim();
        if (byId('demofind' + cleanId).value === '-1'
                && !window.confirm('Document is not assigned to any patient, do you still want to file it?')) {
            return false;
        }
        return forceFileDoc(cleanId);
    }

    function forceFileDoc(docId) {
        const cleanId = String(docId).trim();
        return window.CarlosDocumentMetadata.file(cleanId, () => {
            const row = byId('labdoc_' + cleanId);
            if (row) row.style.display = 'none';
            updateDocLabData(cleanId, true);
            removeDocFromQueue(cleanId);
        });
    }

    function showPageImg(docid, pn, cp) {
        if (docid && pn && cp) {
            const img = byId('docImg_' + docid);
            const url = cp + '/documentManager/ManageDocumentViewPage?doc_no='
                + encodeURIComponent(docid) + '&curPage=' + encodeURIComponent(pn);
            window.CarlosDocumentImages.load(img, url);
        }
    }

    function nextPage(docid, cp) {
        let curPage = Number(byId('curPage_' + docid).value);
        const totalPage = Number(byId('totalPage_' + docid).value);
        curPage++;
        if (curPage > totalPage) curPage = totalPage;
        byId('curPage_' + docid).value = String(curPage);
        showPageImg(docid, curPage, cp);
        if (curPage >= totalPage) {
            hideNext(docid);
            showPrev(docid);
        } else {
            showNext(docid);
            showPrev(docid);
        }
    }

    function prevPage(docid, cp) {
        let curPage = Number(byId('curPage_' + docid).value);
        curPage--;
        if (curPage < 1) curPage = 1;
        byId('curPage_' + docid).value = String(curPage);
        showPageImg(docid, curPage, cp);
        if (curPage === 1) {
            hidePrev(docid);
            showNext(docid);
        } else {
            showPrev(docid);
            showNext(docid);
        }
    }

    function firstPage(docid, cp) {
        byId('curPage_' + docid).value = '1';
        showPageImg(docid, 1, cp);
        hidePrev(docid);
        showNext(docid);
    }

    function lastPage(docid, cp) {
        const totalPage = byId('totalPage_' + docid).value;
        byId('curPage_' + docid).value = totalPage;
        showPageImg(docid, totalPage, cp);
        hideNext(docid);
        showPrev(docid);
    }

    function hidePrev(docid) {
        byId('prevP_' + docid).style.display = 'none';
        byId('firstP_' + docid).style.display = 'none';
    }

    function hideNext(docid) {
        byId('nextP_' + docid).style.display = 'none';
        byId('lastP_' + docid).style.display = 'none';
    }

    function showPrev(docid) {
        byId('prevP_' + docid).style.display = 'inline';
        byId('firstP_' + docid).style.display = 'inline';
    }

    function showNext(docid) {
        byId('nextP_' + docid).style.display = 'inline';
        byId('lastP_' + docid).style.display = 'inline';
    }

    Object.assign(window, {
        removeLink, handleDocSave, renderCalendar, removeReport, refreshView, refreshAndFile,
        addDocToList, showPDF, removeFirstPage, rotate180, rotate90, split, showDocInQueue,
        updateLabDemoStatus, sendMRP, changeView, popupMsg, popupTickler, popupStart, reportWindow,
        checkAll, wrapUp, showFirstTime, bufferAndShow, showDocLab, showhideSubCat, un_bold,
        showPageNumber, showTypePageNumber, setTotalRows, checkBox, navigatePage, syncCB,
        showAb_Normal, showSubType, showAllDocLabs, showCategory, showThisPatientDocs,
        popupConsultation, checkType, updateDocLabData, removeDocFromQueue, updateSideNav,
        updateSideNavInQueue, resetCurrentFirstDocLab, focusFirstDocLab, addDocToPatient,
        updatePatientDocLabNav, normalizePatientNumber, saveNext, redrawDocument, updateDocument,
        updateStatus, fileDoc, forceFileDoc, showPageImg, nextPage, prevPage, firstPage, lastPage,
        hidePrev, hideNext, showPrev, showNext
    });

    carlosPage.on('click', {
        'mds.queues.showQueue': (button) => {
            resetCurrentFirstDocLab();
            showDocInQueue(button.dataset.queueId || '');
        }
    });

    carlosPage.start('mds.queues', (root) => {
        const settings = JSON.parse(root.dataset.settings || '{}');
        contextpath = root.dataset.carlosContextPath || '';
        window.ctx = contextpath;
        window.contextpath = contextpath;
        documentLabel = settings.documentLabel || 'Documents';
        hl7Label = settings.hl7Label || 'HL7';
        window.current_first_doclab = 0;
        window.typeDocLab = settings.typeDocLab || {};
        window.docType = settings.docType || {};
        window.patientDocs = settings.patientDocs || {};
        window.patientIdNames = settings.patientIdNames || {};
        window.docStatus = settings.docStatus || {};
        window.normals = settings.normals || [];
        window.abnormals = settings.abnormals || [];
        window.patientIds = settings.patientIds || [];
        window.queueDocNos = settings.queueDocNos || {};
        window.providerNo = settings.providerNo || '';
        window.searchProviderNo = settings.searchProviderNo || '';
        window.types = ['DOC'];
        window.addEventListener('scroll', () => {
            bufferAndShow();
        });
    });
}());
