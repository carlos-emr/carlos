/**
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
 * Modifications by CARLOS Contributors, 2026: derived from displayDocumentDescriptionTemplate.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let useDocumentDescriptionTemplateType;
    // A reader of the clinic-wide list without write sees the list but no Add/Update/Delete.
    let templatesEditable = false;
    let emptyMessage = '';
    let urls = {};

    function showEditControl(control, visible) {
        control.style.visibility = visible && templatesEditable ? 'visible' : 'hidden';
    }

    function reportTemplateError() {
        document.getElementById('templateStatus').textContent =
            'The document description request failed. Your changes may not have been saved. Reload and try again.';
    }

    async function templateRequest(url, data) {
        if (window.csrfTokenReady) await window.csrfTokenReady;
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (!csrfEl || !csrfEl.value) throw new Error('CSRF token is unavailable');
        const response = await fetch(url, {
            method: 'POST', credentials: 'same-origin',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': csrfEl.value
            },
            body: data
        });
        if (!response.ok || response.redirected) throw new Error('Document description request failed');
        // Keep errors visible until reload: a concurrent successful read must
        // not hide an earlier failed write or uncertain save outcome.
        return response.text();
    }

    function adddocDescription() {
        const form = document.docDescriptionForm;
        if (form.docDescription.value.length > 0 && form.docDescriptionShortcut.value.length > 0) {
            const docTypeEl = document.getElementById('docType');
            const docType = docTypeEl.options[docTypeEl.selectedIndex].value;
            const docDescription = form.docDescription.value;
            const docShortcut = form.docDescriptionShortcut.value;
            const providerNo = form.providerNo.value;
            // URLSearchParams encodes each value: the description is typed text, and
            // concatenating it raw cut it off at the first "&" and read "+" as a space.
            const data = new URLSearchParams({
                description: docDescription, shortcut: docShortcut,
                doctype: docType, providerNo: providerNo
            }).toString();
            templateRequest(urls.add, data).then(function () {
                getDocumentDescriptionTemplateFromSelectedDocType();
            }).catch(reportTemplateError);
        } else {
            alert(emptyMessage);
        }
    }

    function updatedocDescription() {
        const form = document.docDescriptionForm;
        if (form.docDescription.value.length > 0 && form.docDescriptionShortcut.value.length > 0) {
            const id = form.descriptionId.value;
            const docTypeEl = document.getElementById('docType');
            const docType = docTypeEl.options[docTypeEl.selectedIndex].value;
            const docDescription = form.docDescription.value;
            const docShortcut = form.docDescriptionShortcut.value;
            const providerNo = form.providerNo.value;
            const data = new URLSearchParams({
                description: docDescription, shortcut: docShortcut,
                doctype: docType, id: id, providerNo: providerNo
            }).toString();
            templateRequest(urls.update, data).then(function () {
                getDocumentDescriptionTemplateFromSelectedDocType();
            }).catch(reportTemplateError);
        } else {
            alert(emptyMessage);
        }
    }

    function deletedocDescription() {
        const form = document.docDescriptionForm;
        if (form.docDescription.value.length > 0 && form.docDescriptionShortcut.value.length > 0) {
            const id = form.descriptionId.value;
            const data = new URLSearchParams({id: id}).toString();
            templateRequest(urls.delete, data).then(function () {
                getDocumentDescriptionTemplateFromSelectedDocType();
            }).catch(reportTemplateError);
        } else {
            alert(emptyMessage);
        }
    }

    function getDocumentDescriptionTemplateFromSelectedDocType() {
        const form = document.docDescriptionForm;
        let docType = '';
        const providerNo = form.providerNo.value;
        const docDescriptionList = document.getElementById('docDescriptionList');
        const docTypeEl = document.getElementById('docType');

        while (docDescriptionList.hasChildNodes()) {
            docDescriptionList.removeChild(docDescriptionList.lastChild);
        }
        if (docTypeEl.selectedIndex > 0) {
            docType = docTypeEl.options[docTypeEl.selectedIndex].value;
            document.getElementById('tblDesc').style.visibility = 'visible';
        } else {
            document.getElementById('tblDesc').style.visibility = 'hidden';
            form.addDescription.style.visibility = 'hidden';
            form.updateDescription.style.visibility = 'hidden';
            form.deleteDescription.style.visibility = 'hidden';
            form.descriptionId.value = '';
            form.docDescription.value = '';
            form.docDescriptionShortcut.value = '';
            return;
        }

        const adoc = document.createElement('div');
        docDescriptionList.appendChild(adoc);
        const data = new URLSearchParams({
            doctype: docType, providerNo: providerNo,
            useDocumentDescriptionTemplateType: useDocumentDescriptionTemplateType
        }).toString();
        templateRequest(urls.byDocType, data).then(function (responseText) {
            const json = JSON.parse(responseText);
            if (json !== null) {
                const mySelect = document.createElement('select');
                mySelect.setAttribute('id', 'docDescList');
                mySelect.addEventListener('change', getDescriptionAndShortcutFromSelectedList);
                let myOption1 = document.createElement('option');
                myOption1.text = '';
                myOption1.value = '';
                mySelect.appendChild(myOption1);

                for (let i = 0; i < json.documentDescriptionTemplate.length; i++) {
                    myOption1 = document.createElement('option');
                    myOption1.text = '(' + json.documentDescriptionTemplate[i].descriptionShortcut + ')      '
                        + json.documentDescriptionTemplate[i].description;
                    myOption1.value = json.documentDescriptionTemplate[i].id;
                    mySelect.appendChild(myOption1);
                }
                document.getElementById('docDescriptionList').appendChild(mySelect);
                getDescriptionAndShortcutFromSelectedList();
            }
        }).catch(reportTemplateError);
    }

    function getDescriptionAndShortcutFromSelectedList() {
        const form = document.docDescriptionForm;
        const listEl = document.getElementById('docDescList');
        if (listEl.selectedIndex <= 0) {
            showEditControl(form.addDescription, true);
            form.updateDescription.style.visibility = 'hidden';
            form.deleteDescription.style.visibility = 'hidden';
            form.descriptionId.value = '';
            form.docDescription.value = '';
            form.docDescriptionShortcut.value = '';
        } else {
            const id = listEl.options[listEl.selectedIndex].value;
            const data = new URLSearchParams({id: id}).toString();
            templateRequest(urls.byId, data).then(function (responseText) {
                const json = JSON.parse(responseText);
                if (json !== null) {
                    form.addDescription.style.visibility = 'hidden';
                    showEditControl(form.updateDescription, true);
                    showEditControl(form.deleteDescription, true);
                    form.descriptionId.value = json.documentDescriptionTemplate.id;
                    form.docDescription.value = json.documentDescriptionTemplate.description;
                    form.docDescriptionShortcut.value = json.documentDescriptionTemplate.descriptionShortcut;
                }
            }).catch(reportTemplateError);
        }
    }

    function checkClinicDefault(savePreference) {
        const form = document.docDescriptionForm;
        if (document.getElementById('useclinicdefault').checked && form.providerNo.value !== 'null') {
            document.getElementById('docTypeTable').style.visibility = 'hidden';
            document.getElementById('tblDesc').style.visibility = 'hidden';
            form.updateDescription.style.visibility = 'hidden';
            form.deleteDescription.style.visibility = 'hidden';
            form.addDescription.style.visibility = 'hidden';
            const data = new URLSearchParams({defaultShortcut: 'Clinic'}).toString();
            if (savePreference) templateRequest(urls.savePreference, data).catch(reportTemplateError);
        } else {
            useDocumentDescriptionTemplateType = form.providerNo.value !== 'null' ? 'User' : 'Clinic';
            const data = new URLSearchParams({defaultShortcut: useDocumentDescriptionTemplateType}).toString();
            if (savePreference) templateRequest(urls.savePreference, data).catch(reportTemplateError);
            document.getElementById('docTypeTable').style.visibility = 'visible';
            document.getElementById('docType').selectedIndex = 0;
            document.getElementById('tblDesc').style.visibility = 'hidden';
            getDocumentDescriptionTemplateFromSelectedDocType();
        }
    }

    carlosPage.start('admin.docDescriptionTemplate', function (form) {
        templatesEditable = form.dataset.templatesEditable === 'true';
        emptyMessage = form.dataset.emptyMessage || '';
        urls = {
            add: form.dataset.addUrl || '',
            update: form.dataset.updateUrl || '',
            delete: form.dataset.deleteUrl || '',
            byDocType: form.dataset.byDocTypeUrl || '',
            byId: form.dataset.byIdUrl || '',
            savePreference: form.dataset.savePreferenceUrl || ''
        };
        checkClinicDefault(false);
    });

    carlosPage.on('click', {
        'admin.docDescriptionTemplate.toggleDefault': function () { checkClinicDefault(true); },
        'admin.docDescriptionTemplate.add': adddocDescription,
        'admin.docDescriptionTemplate.update': updatedocDescription,
        'admin.docDescriptionTemplate.delete': deletedocDescription
    });

    carlosPage.on('change', {
        'admin.docDescriptionTemplate.docType': getDocumentDescriptionTemplateFromSelectedDocType
    });
}());
