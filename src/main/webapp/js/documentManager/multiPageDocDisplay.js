/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: externalized from MultiPageDocDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { contextPath: '', docId: '', totalPage: 0, providerNo: '', curAckStatus: 'N' };
    let msgDelete = '';
    let msgCommentNotSaved = '';
    let curPage = 1;
    let totalPage = 0;

    function appendCsrfToken(form) {
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrfEl) {
            const csrfInput = document.createElement('input');
            csrfInput.type = 'hidden';
            csrfInput.name = 'CSRF-TOKEN';
            csrfInput.value = csrfEl.value;
            form.appendChild(csrfInput);
        } else {
            console.warn('CSRF token not found on page; form submission may be rejected by server.');
        }
    }

    function checkDelete(docId, docDescription) {
        if (window.confirm(msgDelete + ' ' + docDescription)) {
            const form = document.createElement('form');
            form.method = 'post';
            form.action = settings.contextPath + '/documentManager/DocumentDelete';
            const input = document.createElement('input');
            input.type = 'hidden';
            input.name = 'delDocumentNo';
            input.value = docId;
            form.appendChild(input);
            const source = document.createElement('input');
            source.type = 'hidden';
            source.name = 'source';
            source.value = 'popup';
            form.appendChild(source);
            appendCsrfToken(form);
            document.body.appendChild(form);
            form.submit();
        }
    }

    function updateQueryParam(url, key, value) {
        const baseUrl = url.split('?')[0];
        const params = new URLSearchParams(url.split('?')[1] || '');
        params.set(key, value);
        return baseUrl + '?' + params.toString();
    }

    function showPageImg(docid, pn) {
        if (docid && pn) {
            const e = document.getElementById('docImg_' + docid);
            if (e && window.CarlosDocumentImages) {
                const url = updateQueryParam(window.CarlosDocumentImages.source(e), 'curPage', pn);
                window.CarlosDocumentImages.load(e, url);
            }
        }
    }

    function setPageLinks(prevDisplay, nextDisplay) {
        ['prevP', 'firstP', 'prevP2', 'firstP2'].forEach(function (id) {
            const el = document.getElementById(id);
            if (el) {
                el.style.display = prevDisplay;
            }
        });
        ['nextP', 'lastP', 'nextP2', 'lastP2'].forEach(function (id) {
            const el = document.getElementById(id);
            if (el) {
                el.style.display = nextDisplay;
            }
        });
    }

    function nextPage(docid) {
        curPage++;
        document.getElementById('viewedPage_' + docid).textContent = curPage;
        showPageImg(docid, curPage);
        if (curPage === totalPage) {
            setPageLinks('inline', 'none');
        } else {
            setPageLinks('inline', 'inline');
        }
    }

    function prevPage(docid) {
        curPage--;
        if (curPage < 1) {
            curPage = 1;
        }
        document.getElementById('viewedPage_' + docid).textContent = curPage;
        showPageImg(docid, curPage);
        if (curPage === 1) {
            setPageLinks('none', 'inline');
        } else {
            setPageLinks('inline', 'inline');
        }
    }

    function firstPage(docid) {
        curPage = 1;
        document.getElementById('viewedPage_' + docid).textContent = 1;
        showPageImg(docid, curPage);
        setPageLinks('none', 'inline');
    }

    function lastPage(docid) {
        curPage = totalPage;
        document.getElementById('viewedPage_' + docid).textContent = totalPage;
        showPageImg(docid, curPage);
        setPageLinks('inline', 'none');
    }

    function addDocComment(docId, status) {
        const url = settings.contextPath + '/oscarMDS/AddReportComment';
        const formid = '#acknowledgeForm_' + docId;
        const data = new URLSearchParams(window.jQuery(formid).serialize());
        data.set('status', status);
        window.jQuery.ajax({
            type: 'POST',
            url: url,
            data: data.toString(),
            success: function () {
                window.location.reload();
            },
            error: function () {
                window.alert(msgCommentNotSaved);
            }
        });
    }

    function refreshParent() {
        if (window.opener && !window.opener.closed) {
            window.opener.location.reload();
        }
    }

    function updateStatus(formid) {
        const id = formid.split('_')[1];
        if (!id) {
            return false;
        }
        if (document.getElementById('demofind' + id).value === '-1'
                || document.getElementById('saved' + id).value !== 'true') {
            window.alert('Document is not assigned to a patient,please file it');
            return false;
        }
        return window.CarlosDocumentMetadata.acknowledge(formid, function () {
            refreshParent();
            window.close();
        });
    }

    function fileDoc(docId) {
        const trimmed = String(docId).trim();
        if ((document.getElementById('demofind' + trimmed).value === '-1'
                || document.getElementById('saved' + trimmed).value !== 'true')
                && !window.confirm('Document is not assigned and saved to any patient, do you still want to file it?')) {
            return false;
        }
        return window.CarlosDocumentMetadata.file(trimmed, function () {
            refreshParent();
            window.close();
        });
    }

    function sendMRP(ele) {
        const doclabid = ele.id.split('_')[1];
        const demoId = document.getElementById('demofind' + doclabid).value;
        if (demoId === '-1') {
            window.alert('Please enter a valid demographic');
            ele.checked = false;
            return;
        }
        if (!window.confirm('Send to Most Responsible Provider?')) {
            ele.checked = false;
            return;
        }
        const url = settings.contextPath + '/oscarMDS/SendMRP';
        const data = 'demoId=' + encodeURIComponent(demoId) + '&docLabType=DOC&docLabId=' + encodeURIComponent(doclabid);
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        const csrfToken = csrfEl ? csrfEl.value : '';
        fetch(url, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': csrfToken
            },
            credentials: 'same-origin',
            body: data
        }).then(function (response) {
            if (response.ok) {
                ele.disabled = true;
                document.getElementById('mrp_fail_' + doclabid).style.display = 'none';
            } else {
                ele.checked = false;
                document.getElementById('mrp_fail_' + doclabid).style.display = '';
            }
        }).catch(function () {
            ele.checked = false;
            document.getElementById('mrp_fail_' + doclabid).style.display = '';
        });
    }

    function checkObservationDate(formid) {
        const re = /^\d{4}-\d{1,2}-\d{1,2}$/;
        const re2 = /^\d{4}\/\d{1,2}\/\d{1,2}$/;
        const form = document.getElementById(formid);
        const field = form.elements.observationDate;
        if (field.value === '') {
            window.alert('Blank Date: ' + field.value);
            field.focus();
            return false;
        }
        if (!field.value.match(re)) {
            if (!field.value.match(re2)) {
                window.alert('Invalid date format: ' + field.value);
                field.focus();
                return false;
            }
            field.value = field.value.replace('/', '-').replace('/', '-');
        }
        const regs = field.value.split('-');
        if (regs[2] < 1 || regs[2] > 31) {
            window.alert('Invalid value for day: ' + regs[2]);
            field.focus();
            return false;
        }
        if (regs[1] < 1 || regs[1] > 12) {
            window.alert('Invalid value for month: ' + regs[1]);
            field.focus();
            return false;
        }
        const maxYear = (new Date()).getFullYear();
        if (regs[0] < 1902 || regs[0] > maxYear) {
            window.alert('Invalid value for year: ' + regs[0] + ' - must be between 1902 and ' + maxYear);
            field.focus();
            return false;
        }
        if (new Date(regs[0], regs[1] - 1, regs[2]).getDate() !== Number(regs[2])) {
            window.alert('Invalid value for day: ' + regs[2]);
            field.focus();
            return false;
        }
        return true;
    }

    function updateDocument(eleId) {
        if (!checkObservationDate(eleId)) {
            return false;
        }
        return window.CarlosDocumentMetadata.save(eleId, function (json, num) {
            const autoEl = document.getElementById('autocompletedemo' + num);
            if (autoEl && json.patientId !== null) {
                autoEl.disabled = true;
            }
            const removeEl = document.getElementById('removeProv' + num);
            if (removeEl) {
                removeEl.parentNode.removeChild(removeEl);
            }
            refreshParent();
        });
    }

    function openPopup(button) {
        const height = button.dataset.height || '700';
        const width = button.dataset.width || '960';
        const url = button.dataset.url || '';
        const name = button.dataset.windowName || 'document_popup';
        if (typeof window.popup === 'function') {
            window.popup(Number(height), Number(width), url, name);
        } else {
            window.open(url, name, 'height=' + height + ',width=' + width + ',location=no,scrollbars=yes,resizable=yes');
        }
    }

    window.carlosPage.start('documentManager.multiPageDocDisplay', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        msgDelete = root.dataset.msgDelete || '';
        msgCommentNotSaved = root.dataset.msgCommentNotSaved || '';
        totalPage = Number(settings.totalPage || 0);
        window.ctx = window.CarlosDocumentMetadataContext || settings.contextPath;

        const docId = settings.docId || '';
        if (typeof window.initProviderAutocomplete === 'function') {
            window.initProviderAutocomplete('#autocompleteprov' + docId, settings.contextPath,
                function (providerNo, firstName, lastName) {
                    document.getElementById('provfind' + docId).value = providerNo;
                    const removeLink = document.createElement('button');
                    removeLink.type = 'button';
                    removeLink.className = 'link-button';
                    removeLink.id = 'removeProv' + docId;
                    removeLink.setAttribute('data-on-click', 'documentManager.multiPageDocDisplay.removeProv');
                    removeLink.textContent = ' -remove- ';
                    const row = document.createElement('div');
                    row.appendChild(document.createTextNode(lastName + ' ' + firstName));
                    const hidden = document.createElement('input');
                    hidden.type = 'hidden';
                    hidden.name = 'flagproviders';
                    hidden.value = providerNo;
                    row.appendChild(hidden);
                    row.appendChild(removeLink);
                    document.getElementById('providerList' + docId).appendChild(row);
                    document.getElementById('autocompleteprov' + docId).value = '';
                });
        }
        if (document.getElementById('autocompletedemo' + docId)
                && typeof window.initDemographicAutocomplete === 'function') {
            window.initDemographicAutocomplete('#autocompletedemo' + docId, settings.contextPath,
                function (demographicNo, formattedName, formattedDob) {
                    document.getElementById('demofind' + docId).value = demographicNo;
                    const field = document.getElementById('autocompletedemo' + docId);
                    field.value = formattedName + '(' + formattedDob + ')';
                    if (Array.isArray(window.selectedDemos)) {
                        window.selectedDemos.push(field.value);
                    }
                    document.getElementById('save' + docId).disabled = false;
                });
        }
    });

    window.carlosPage.on('click', {
        'documentManager.multiPageDocDisplay.firstPage': (btn) => firstPage(btn.dataset.docId),
        'documentManager.multiPageDocDisplay.prevPage': (btn) => prevPage(btn.dataset.docId),
        'documentManager.multiPageDocDisplay.nextPage': (btn) => nextPage(btn.dataset.docId),
        'documentManager.multiPageDocDisplay.lastPage': (btn) => lastPage(btn.dataset.docId),
        'documentManager.multiPageDocDisplay.sendMrp': (checkbox) => sendMRP(checkbox),
        'documentManager.multiPageDocDisplay.removeProv': (btn) => {
            if (typeof window.removeProv === 'function') {
                window.removeProv(btn);
            } else if (btn.parentNode) {
                btn.parentNode.remove();
            }
        },
        'documentManager.multiPageDocDisplay.comment': (btn) => addDocComment(btn.dataset.docId, btn.dataset.ackStatus),
        'documentManager.multiPageDocDisplay.forward': (btn) => {
            if (typeof window.ForwardSelectedRows === 'function') {
                window.ForwardSelectedRows(btn.dataset.docId + ':DOC', null, null);
            }
        },
        'documentManager.multiPageDocDisplay.file': (btn) => fileDoc(btn.dataset.docId),
        'documentManager.multiPageDocDisplay.popup': (btn) => openPopup(btn),
        'documentManager.multiPageDocDisplay.deleteDoc': (btn) => checkDelete(btn.dataset.docId, btn.dataset.docDescription)
    });

    window.carlosPage.on('submit', {
        'documentManager.multiPageDocDisplay.save': (form, event) => {
            event.preventDefault();
            updateDocument(form.id);
        },
        'documentManager.multiPageDocDisplay.acknowledge': (form, event) => {
            event.preventDefault();
            updateStatus(form.id);
        }
    });

    window.carlosPage.on('change', {
        'documentManager.multiPageDocDisplay.checkSave': (input) => {
            if (typeof window.checkSave === 'function') {
                window.checkSave(input.dataset.docId);
            }
        }
    });

    window.carlosPage.on('mouseover', {
        'documentManager.multiPageDocDisplay.renderCalendar': (el) => {
            if (typeof window.Calendar !== 'undefined') {
                window.Calendar.setup({
                    inputField: el.dataset.inputId,
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: el.id
                });
            }
        }
    });
}());
