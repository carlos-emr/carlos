/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: externalized from documentReport.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        contextPath: '',
        deleteUrl: '',
        undeleteUrl: '',
        reportUrl: '',
        datatablesLanguageUrl: '',
        msgDelete: '',
        msgNoDocSelected: '',
        msgCsrfTokenMissing: '',
        settings: {}
    };

    function showListAlert(message) {
        const container = document.getElementById('docListAlertContainer');
        if (!container) {
            return;
        }
        const msgNode = document.createTextNode(message);
        const alertDiv = document.createElement('div');
        alertDiv.className = 'alert alert-danger alert-dismissible fade show';
        alertDiv.setAttribute('role', 'alert');
        alertDiv.appendChild(msgNode);
        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'btn-close';
        closeBtn.setAttribute('data-bs-dismiss', 'alert');
        closeBtn.setAttribute('aria-label', 'Close');
        alertDiv.appendChild(closeBtn);
        container.replaceChildren(alertDiv);
    }

    function appendCsrfToken(form) {
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (!csrfEl || !csrfEl.value) {
            console.warn('CSRF token not found on page; document action not submitted.');
            return false;
        }
        const csrfInput = document.createElement('input');
        csrfInput.type = 'hidden';
        csrfInput.name = 'CSRF-TOKEN';
        csrfInput.value = csrfEl.value;
        form.appendChild(csrfInput);
        return true;
    }

    function submitDocAction(paramName, docId) {
        const form = document.createElement('form');
        form.method = 'post';
        if (paramName === 'delDocumentNo') {
            form.action = config.deleteUrl;
        } else if (paramName === 'undelDocumentNo') {
            form.action = config.undeleteUrl;
        } else {
            form.action = config.reportUrl;
        }
        const settings = config.settings || {};
        const fields = {};
        fields[paramName] = docId;
        fields.function = settings.module || '';
        fields.functionid = settings.moduleId || '';
        fields.viewstatus = config.viewStatus || 'active';
        fields.source = 'report';
        if (settings.showScheduleNav) {
            fields.scheduleNav = '1';
        }
        Object.keys(fields).forEach(function (key) {
            const input = document.createElement('input');
            input.type = 'hidden';
            input.name = key;
            input.value = fields[key];
            form.appendChild(input);
        });
        if (!appendCsrfToken(form)) {
            showListAlert(config.msgCsrfTokenMissing);
            return;
        }
        document.body.appendChild(form);
        form.submit();
    }

    function popup1(height, width, url, windowName) {
        const windowprops = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, windowName, windowprops);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window.self;
            }
            popup.focus();
        }
    }

    function verifyChecks(form) {
        if (!form || !form.docNo) {
            showListAlert(config.msgNoDocSelected);
            return false;
        }
        let oneChecked = 0;
        if (form.docNo.length) {
            for (let i = 0; i < form.docNo.length; i++) {
                if (form.docNo[i].checked) {
                    oneChecked++;
                    break;
                }
            }
        } else {
            oneChecked = form.docNo.checked ? 1 : 0;
        }
        if (oneChecked === 0) {
            showListAlert(config.msgNoDocSelected);
            return false;
        }
        return true;
    }

    function setupOpenerRefresh() {
        const settings = config.settings || {};
        if (settings.updateParent !== 'true') {
            return;
        }
        const parentId = settings.parentAjaxId || '';
        const parent = window.opener;
        if (parent && !parent.closed) {
            if (parentId === 'docs' && typeof parent.reloadNav === 'function'
                    && parent.document.getElementById('docs')) {
                parent.reloadNav('docs');
                return;
            }
            if (parent.URLs && Object.prototype.hasOwnProperty.call(parent.URLs, parentId)
                    && typeof parent.popLeftColumn === 'function') {
                parent.popLeftColumn(parent.URLs[parentId], parentId, parentId);
                return;
            }
        }
        console.warn('documentReport: parent refresh skipped for parentAjaxId=' + parentId);
    }

    function closeReportWindow() {
        if (window.opener) {
            window.close();
        } else {
            try {
                window.open(window.location, '_self').close();
            } catch {
                window.history.back();
            }
        }
    }

    function navigateWithFilter(params) {
        const settings = config.settings || {};
        const query = new URLSearchParams();
        query.set('function', settings.module || '');
        query.set('functionid', settings.moduleId || '');
        if (params.view !== undefined) {
            query.set('view', params.view);
        }
        if (params.viewstatus !== undefined) {
            query.set('viewstatus', params.viewstatus);
        }
        if (settings.showScheduleNav) {
            query.set('scheduleNav', '1');
        }
        window.location.href = '?' + query.toString();
    }

    window.popup1 = popup1;

    window.carlosPage.start('documentManager.documentReport', function (root) {
        config = {
            contextPath: root.dataset.contextPath || '',
            deleteUrl: root.dataset.deleteUrl || '',
            undeleteUrl: root.dataset.undeleteUrl || '',
            reportUrl: root.dataset.reportUrl || '',
            datatablesLanguageUrl: root.dataset.datatablesLanguageUrl || '',
            viewStatus: root.dataset.viewStatus || 'active',
            msgDelete: root.dataset.msgDelete || '',
            msgNoDocSelected: root.dataset.msgNoDocSelected || '',
            msgCsrfTokenMissing: root.dataset.msgCsrfTokenMissing || '',
            settings: JSON.parse(root.dataset.settings || '{}')
        };

        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.autocomplete) {
            window.jQuery('#docSubClass').autocomplete({
                source: config.settings.subClasses || []
            });
        }
        setupOpenerRefresh();
        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            window.jQuery("table[id^='tblDocs']").DataTable({
                ordering: true,
                columnDefs: [{ orderable: false, targets: [0, 7] }],
                lengthMenu: [
                    [-1, 10, 20, 50, 100, 200],
                    ['All', 10, 20, 50, 100, 200]
                ],
                order: [[5, 'desc']],
                language: {
                    url: config.datatablesLanguageUrl
                }
            });
        }
    });

    window.carlosPage.on('change', {
        'documentManager.documentReport.filterStatus': (select) => {
            navigateWithFilter({
                view: (config.settings && config.settings.view) || 'all',
                viewstatus: select.value
            });
        },
        'documentManager.documentReport.filterType': (select) => {
            navigateWithFilter({
                view: select.value
            });
        },
        'documentManager.documentReport.selectAll': (checkbox) => {
            const table = checkbox.closest('table');
            const targetClass = checkbox.dataset.targetClass;
            if (!table || !targetClass) {
                return;
            }
            const boxes = table.getElementsByClassName(targetClass);
            for (let i = 0; i < boxes.length; i++) {
                boxes[i].checked = checkbox.checked;
            }
        }
    });

    window.carlosPage.on('click', {
        'documentManager.documentReport.openPopup': (button) => {
            popup1(
                Number(button.dataset.height || 500),
                Number(button.dataset.width || 700),
                button.dataset.url || '',
                button.dataset.windowName || 'document_popup');
        },
        'documentManager.documentReport.viewDoc': (button) => {
            if (typeof window.popupFocusPage === 'function') {
                window.popupFocusPage(500, 700, button.dataset.url || '', 'demographic_document');
            } else {
                popup1(500, 700, button.dataset.url || '', 'demographic_document');
            }
        },
        'documentManager.documentReport.deleteDoc': (button) => {
            if (window.confirm(config.msgDelete + ' ' + (button.dataset.docDescription || ''))) {
                submitDocAction('delDocumentNo', button.dataset.docId || '');
            }
        },
        'documentManager.documentReport.undeleteDoc': (button) => {
            submitDocAction('undelDocumentNo', button.dataset.docId || '');
        },
        'documentManager.documentReport.closeWindow': () => closeReportWindow(),
        'documentManager.documentReport.combinePdf': (button) => {
            const form = button.form;
            if (verifyChecks(form)) {
                form.action = button.dataset.action || form.action;
                form.submit();
            }
        }
    });
}());
