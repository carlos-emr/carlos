/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * CARLOS EMR Project - https://github.com/carlos-emr/carlos
 */
(function () {
    'use strict';

    let settings = null;
    let statusOutput = null;
    let rowQueue = Promise.resolve();

    function setStatus(message) {
        if (statusOutput) {
            statusOutput.textContent = message;
        }
    }

    function openSearchPopup(url, features) {
        const popup = features ? window.open(url, 'demographic_search', features) : window.open(url, 'demographic_search');
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    function enqueueRow(url, counterId, containerId, afterInsert) {
        const run = async () => {
            const counter = document.getElementById(counterId);
            const container = document.getElementById(containerId);
            if (!counter || !container) {
                return;
            }
            const total = Number.parseInt(counter.value || '0', 10) + 1;
            counter.value = String(total);
            try {
                const response = await carlosPage.get(url + '&id=' + encodeURIComponent(String(total)));
                const html = await response.text();
                const template = document.createElement('template');
                template.innerHTML = html;
                // Row scripts and stylesheets are linked directly by ManageContacts.jsp.
                template.content.querySelectorAll('script, link').forEach((node) => node.remove());
                const nodes = [...template.content.childNodes];
                container.append(template.content);
                nodes.forEach((node) => {
                    if (node instanceof Element) {
                        carlosPage.begin(node);
                    }
                });
                if (typeof afterInsert === 'function') {
                    afterInsert(total);
                }
                setStatus('');
            } catch (error) {
                const message = error && error.status === 401 ? settings.signedOutMessage : settings.loadRowErrorMessage;
                setStatus(message || '');
            }
        };
        rowQueue = rowQueue.then(run, run);
        return rowQueue;
    }

    function setSelect(id, type, name, val) {
        const elements = document.querySelectorAll('select[name="' + type + '_' + id + '.' + name + '"]');
        elements.forEach((select) => {
            if (name === 'role' && val !== '' && !Array.from(select.options).some((option) => option.value === val)) {
                select.add(new Option(val, val));
            }
            select.value = val;
            if (select.value !== val) {
                select.value = '';
            }
        });
    }

    function setSelectExisting(id, type, name, val) {
        document.querySelectorAll('select[name="' + type + '_' + id + '.' + name + '"]').forEach((select) => {
            select.disabled = true;
            select.value = val;
        });
    }

    function setInput(id, type, name, val) {
        document.querySelectorAll('input[name="' + type + '_' + id + '.' + name + '"]').forEach((input) => {
            input.value = val;
        });
    }

    function setChecked(id, type, name) {
        document.querySelectorAll('input[name="' + type + '_' + id + '.' + name + '"]').forEach((input) => {
            input.checked = true;
        });
    }

    function setTextarea(id, type, name, val) {
        document.querySelectorAll('textarea[name="' + type + '_' + id + '.' + name + '"]').forEach((area) => {
            area.value = val;
        });
    }

    function appendDeleteInput(fieldName, value) {
        const form = document.forms.namedItem('contactForm');
        if (!form) {
            return;
        }
        const hidden = document.createElement('input');
        hidden.type = 'hidden';
        hidden.name = fieldName;
        hidden.value = value;
        form.appendChild(hidden);
    }

    // Called by js/demographic/contact-row.js.
    window.deleteContact = (id) => {
        const field = document.querySelector('input[name="contact_' + id + '.id"]');
        appendDeleteInput('contact.delete', field ? field.value : '');
        const row = document.getElementById('contact_' + id);
        if (row) {
            row.remove();
        }
    };

    // Called by js/demographic/procontact.js.
    window.deleteProContact = (id) => {
        const field = document.querySelector('input[name="procontact_' + id + '.id"]');
        appendDeleteInput('procontact.delete', field ? field.value : '');
        const row = document.getElementById('procontact_' + id);
        if (row) {
            row.remove();
        }
    };

    function searchDemographic(nameEl, valueEl) {
        const params = new URLSearchParams({
            caisi: 'true',
            formName: 'contactForm',
            elementName: nameEl,
            elementId: valueEl,
            keyword: '',
            search_mode: 'search_name'
        });
        openSearchPopup(settings.demographicSearchUrl + '?' + params.toString(),
            'width=900,height=650,scrollbars=yes,resizable=yes');
    }

    function searchProvider(nameEl, valueEl) {
        const params = new URLSearchParams({
            custom: 'true',
            form: 'contactForm',
            elementName: nameEl,
            elementId: valueEl
        });
        openSearchPopup(settings.providerSearchUrl + '?' + params.toString());
    }

    function searchContact(nameEl, valueEl) {
        const params = new URLSearchParams({
            form: 'contactForm',
            elementName: nameEl,
            elementId: valueEl
        });
        openSearchPopup(settings.contactSearchUrl + '?' + params.toString());
    }

    function searchProContact(nameEl, valueEl) {
        const params = new URLSearchParams({
            form: 'contactForm',
            elementName: nameEl,
            elementId: valueEl,
            contactType: String(settings.contactType)
        });
        openSearchPopup(settings.proContactSearchUrl + '?' + params.toString());
    }

    function searchProfessionalSpecialist(nameEl, valueEl) {
        const params = new URLSearchParams({
            form: 'contactForm',
            elementName: nameEl,
            elementId: valueEl
        });
        openSearchPopup(settings.specialistSearchUrl + '?' + params.toString());
    }

    // Called by js/demographic/contact-row.js.
    window.doPersonalSearch = (id) => {
        const select = document.querySelector('select[name="contact_' + id + '.type"]');
        if (!select || !settings) {
            return;
        }
        const type = select.value;
        if (type === String(settings.demographicType)) {
            searchDemographic('contact_' + id + '.contactName', 'contact_' + id + '.contactId');
        } else if (type === String(settings.contactType)) {
            searchContact('contact_' + id + '.contactName', 'contact_' + id + '.contactId');
        }
    };

    // Called by js/demographic/procontact.js.
    window.doProfessionalSearch = (id) => {
        const select = document.querySelector('select[name="procontact_' + id + '.type"]');
        if (!select || !settings) {
            return;
        }
        const type = select.value;
        if (type === String(settings.providerType)) {
            searchProvider('procontact_' + id + '.contactName', 'procontact_' + id + '.contactId');
        } else if (type === String(settings.contactType)) {
            searchProContact('procontact_' + id + '.contactName', 'procontact_' + id + '.contactId');
        } else if (type === String(settings.specialistType)) {
            searchProfessionalSpecialist('procontact_' + id + '.contactName', 'procontact_' + id + '.contactId');
        }
    };

    function addPersonalRow(searchMode, afterInsert) {
        return enqueueRow(settings.personalRowUrl + '?search=' + encodeURIComponent(searchMode),
            'contact_num', 'contact_container', afterInsert);
    }

    function addProfessionalRow(searchMode, afterInsert) {
        return enqueueRow(settings.professionalRowUrl + '?search=' + encodeURIComponent(searchMode),
            'procontact_num', 'procontact_container', afterInsert);
    }

    carlosPage.on('click', {
        'manage-contacts.add-personal': () => {
            if (settings) {
                addPersonalRow('Search');
            }
        },
        'manage-contacts.add-professional': () => {
            if (settings) {
                addProfessionalRow('Search');
            }
        }
    });

    carlosPage.start('demographic.manage-contacts', (root) => {
        settings = JSON.parse(root.dataset.settings);
        statusOutput = document.getElementById('manageContactsStatus');

        for (const dc of settings.contacts || []) {
            addPersonalRow('', (num) => {
                setInput(num, 'contact', 'id', String(dc.id));
                setSelect(num, 'contact', 'role', dc.role || '');
                setSelectExisting(num, 'contact', 'type', String(dc.type));
                setSelect(num, 'contact', 'consentToContact', dc.consentToContact || '');
                setSelect(num, 'contact', 'active', dc.active ? '1' : '0');
                setInput(num, 'contact', 'contactId', dc.contactId || '');
                setInput(num, 'contact', 'contactName', dc.contactName || '');
                setTextarea(num, 'contact', 'note', dc.note || '');
                if (dc.sdm) {
                    setChecked(num, 'contact', 'sdm');
                }
                if (dc.ec) {
                    setChecked(num, 'contact', 'ec');
                }
            });
        }

        for (const dc of settings.proContacts || []) {
            addProfessionalRow('', (num) => {
                setInput(num, 'procontact', 'id', String(dc.id));
                setSelect(num, 'procontact', 'role', dc.role || '');
                setSelect(num, 'procontact', 'consentToContact', dc.consentToContact || '');
                setSelect(num, 'procontact', 'active', dc.active ? '1' : '0');
                setSelectExisting(num, 'procontact', 'type', String(dc.type));
                setInput(num, 'procontact', 'contactId', dc.contactId || '');
                setInput(num, 'procontact', 'contactName', dc.contactName || '');
            });
        }
    });
}());
