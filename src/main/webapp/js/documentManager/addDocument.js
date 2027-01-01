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
 * Modifications by CARLOS Contributors, 2026: externalized from addDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};
    let messages = {};

    function showDocAlert(containerId, message) {
        const container = document.getElementById(containerId);
        if (!container) {
            return;
        }
        const alertDiv = document.createElement('div');
        alertDiv.className = 'alert alert-danger alert-dismissible fade show';
        alertDiv.setAttribute('role', 'alert');
        alertDiv.appendChild(document.createTextNode(message));
        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'btn-close';
        closeBtn.setAttribute('data-bs-dismiss', 'alert');
        closeBtn.setAttribute('aria-label', 'Close');
        alertDiv.appendChild(closeBtn);
        container.replaceChildren(alertDiv);
    }

    function descriptionTooLong(field, limit) {
        if (!field || Array.from(field.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length <= limit) {
            return false;
        }
        field.classList.add('is-invalid');
        field.focus();
        return true;
    }

    function checkDefaultValue(field) {
        if (field.value === settings.defaultDesc
                || field.value === settings.defaultType
                || field.value === settings.defaultHtml) {
            field.value = '';
        }
    }

    function checkDefaultDate(field) {
        if (field.value === settings.todayDate) {
            field.value = '';
        }
    }

    function submitUpload(form) {
        form.Submit.disabled = true;
        if (!window.validDate('observationDate')) {
            showDocAlert('docAlertContainer', messages.invalidDate);
            form.Submit.disabled = false;
            return false;
        }
        if (descriptionTooLong(form.docDesc, settings.descriptionMaxLength)) {
            showDocAlert('docAlertContainer', messages.descriptionTooLong);
            form.Submit.disabled = false;
            return false;
        }
        return true;
    }

    function submitUploadLink(form) {
        form.Submit.disabled = true;
        if (descriptionTooLong(form.docDesc, settings.linkDescriptionMaxLength)) {
            showDocAlert('linkAlertContainer', messages.linkDescriptionTooLong);
            form.Submit.disabled = false;
            return false;
        }
        return true;
    }

    function promptNewDocType(selectId, alertContainerId) {
        const newOpt = window.prompt(messages.enterNewDocType, '');
        if (newOpt === null) {
            return;
        }
        if (newOpt !== '') {
            const select = document.getElementById(selectId);
            select.options[select.length] = new Option(newOpt, newOpt);
            select.options[select.length - 1].selected = true;
        } else {
            showDocAlert(alertContainerId, messages.invalidEntry);
        }
    }

    window.carlosPage.start('documentManager.addDocument', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        messages = {
            descriptionTooLong: root.dataset.msgDescriptionTooLong || '',
            linkDescriptionTooLong: root.dataset.msgLinkDescriptionTooLong || '',
            invalidDate: root.dataset.msgInvalidDate || '',
            invalidEntry: root.dataset.msgInvalidEntry || '',
            enterNewDocType: root.dataset.msgEnterNewDocType || ''
        };
        if (typeof window.bootstrap !== 'undefined' && window.bootstrap.Collapse) {
            if (settings.openLinkPanel) {
                const linkEl = document.getElementById('addLinkDiv');
                if (linkEl) {
                    window.bootstrap.Collapse.getOrCreateInstance(linkEl).show();
                }
            }
            if (settings.openDocPanel) {
                const docEl = document.getElementById('addDocDiv');
                if (docEl) {
                    window.bootstrap.Collapse.getOrCreateInstance(docEl).show();
                }
            }
        }
    });

    window.carlosPage.on('submit', {
        'documentManager.addDocument.submitDoc': (form, event) => {
            if (!submitUpload(form)) {
                event.preventDefault();
            }
        },
        'documentManager.addDocument.submitLink': (form, event) => {
            if (!submitUploadLink(form)) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('click', {
        'documentManager.addDocument.newDocType': () => promptNewDocType('docType', 'docAlertContainer'),
        'documentManager.addDocument.newDocTypeLink': () => promptNewDocType('docType1', 'linkAlertContainer'),
        'documentManager.addDocument.openAddHtml': (button) => {
            if (typeof window.popup1 === 'function') {
                window.popup1(450, 600, button.dataset.url || '', 'addhtml');
            }
        },
        'documentManager.addDocument.cancel': (button) => {
            window.location.href = button.dataset.url || '';
        },
        'documentManager.addDocument.clearDefaultDate': (field) => checkDefaultDate(field)
    });

    window.carlosPage.on('focus', {
        'documentManager.addDocument.clearDefault': (field) => checkDefaultValue(field)
    });
}());
