/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function readSettings(root) {
        try {
            return JSON.parse(root.dataset.settings || '{}');
        } catch (err) {
            return {};
        }
    }

    function popupPage(url, windowName) {
        const props = 'height=700,width=800,location=no,scrollbars=yes,menubars=no,status=yes,toolbars=no,resizable=yes,top=10,left=200';
        const popup = window.open(String(url), windowName, props);
        if (popup) {
            if (!popup.opener) {
                popup.opener = window.self;
            }
            popup.focus();
        }
    }

    function updateOpenerAjax() {
        const parentAjaxId = settings.parentAjaxId || '';
        try {
            if (parentAjaxId && parentAjaxId !== 'null' && window.opener && !window.opener.closed
                && window.opener.document && window.opener.document.forms.encForm) {
                window.opener.document.forms.encForm.elements.reloadDiv.value = parentAjaxId;
                window.opener.updateNeeded = true;
            }
        } catch (err) {
            // Cross-origin or closed opener: nothing to update.
        }
    }

    function initDataTable(config) {
        if (!window.jQuery || !window.jQuery.fn || !window.jQuery.fn.DataTable) {
            return;
        }
        const table = document.getElementById('efmTable');
        if (!table || window.jQuery.fn.DataTable.isDataTable(table)) {
            return;
        }
        const options = {
            pageLength: 15,
            lengthMenu: [[15, 30, 60, 120, -1], [15, 30, 60, 120, settings.allLabel || 'All']],
            order: config.order,
            language: {
                url: settings.dataTablesLangUrl || ''
            }
        };
        if (config.columnDefs) {
            options.columnDefs = config.columnDefs;
        }
        window.jQuery(table).DataTable(options);
    }

    function bindPageHide() {
        window.addEventListener('pagehide', (event) => {
            if (!event.persisted) {
                updateOpenerAjax();
            }
        });
    }

    function initFormsAdd(root) {
        settings = readSettings(root);
        bindPageHide();
        initDataTable({order: [[0, 'asc']]});
    }

    function initPatientList(root) {
        settings = readSettings(root);
        bindPageHide();
        initDataTable({order: [2], columnDefs: [{orderable: false, targets: 3}]});
    }

    function initPatientDeletedList(root) {
        settings = readSettings(root);
        bindPageHide();
        initDataTable({order: [2]});
    }

    function initPatientSingleList(root) {
        settings = readSettings(root);
        bindPageHide();
    }

    function initIndependentList(root) {
        settings = readSettings(root);
    }

    window.carlosPage.start('eform.formsListAdd', initFormsAdd);
    window.carlosPage.start('eform.patientFormList', initPatientList);
    window.carlosPage.start('eform.patientFormListDeleted', initPatientDeletedList);
    window.carlosPage.start('eform.patientFormListSingle', initPatientSingleList);
    window.carlosPage.start('eform.independentList', initIndependentList);

    window.carlosPage.on('click', {
        'eform.openForm': (link, event) => {
            event.preventDefault();
            popupPage(link.href, link.dataset.window || 'FormWindow');
        },
        'eform.openAdminPopup': (link, event) => {
            event.preventDefault();
            if (typeof window.popup === 'function') {
                window.popup(600, 1200, link.href, link.dataset.window || 'manageeforms');
            } else {
                popupPage(link.href, link.dataset.window || 'manageeforms');
            }
        },
        'eform.showAllGroups': (link, event) => {
            event.preventDefault();
            const form = link.closest('form');
            const input = document.getElementById('group_view');
            if (input) {
                input.value = '';
            }
            if (form) {
                form.submit();
            }
        },
        'eform.selectGroup': (link, event) => {
            event.preventDefault();
            const input = document.getElementById('group_view');
            const form = link.closest('form');
            if (input) {
                input.value = link.dataset.groupName || '';
            }
            if (form) {
                form.submit();
            }
        },
        'eform.confirmDeleteForm': (control, event) => {
            event.preventDefault();
            if (!window.confirm(settings.confirmDeleteMessage || 'Are you sure you want to delete this eform?')) {
                return;
            }
            const form = control.closest('form');
            if (!form) {
                return;
            }
            if (control.dataset.useSubmitHelper === 'true') {
                if (typeof window.carlosSubmitForm === 'function') {
                    window.carlosSubmitForm(form);
                } else {
                    window.alert(settings.reloadWarningMessage || 'This page did not finish loading. Please reload it and try again.');
                }
            } else {
                form.submit();
            }
        },
        'eform.confirmRestoreForm': (control, event) => {
            event.preventDefault();
            if (!window.confirm(settings.confirmRestoreMessage || 'Are you sure you want to restore this eform?')) {
                return;
            }
            if (typeof window.carlosPostForm === 'function') {
                window.carlosPostForm(settings.unRemoveUrl, {
                    fdid: control.dataset.fdid || '',
                    demographic_no: control.dataset.demographicNo || '',
                    parentAjaxId: control.dataset.parentAjaxId || '',
                    appointment: settings.appointment || '',
                    orderby: settings.orderByRequest || ''
                });
            }
        },
        'eform.confirmRestoreIndependent': (control, event) => {
            event.preventDefault();
            if (!window.confirm(settings.confirmRestoreMessage || 'Are you sure you want to restore this eform?')) {
                return;
            }
            if (typeof window.carlosPostForm === 'function') {
                window.carlosPostForm(settings.unRemoveUrl, {
                    callpage: 'independent',
                    fdid: control.dataset.fdid || '',
                    orderby: settings.orderByRequest || ''
                });
            }
        },
        'eform.saveSingleAsPdf': (button, event) => {
            event.preventDefault();
            if (window.jQuery && typeof window.jQuery.fileDownload === 'function' && settings.html2PdfUrl) {
                window.jQuery.fileDownload(settings.html2PdfUrl, {
                    httpMethod: 'POST',
                    data: {content: document.body.innerHTML}
                });
            }
        }
    });
}());
