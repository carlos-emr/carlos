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
 */

(function () {
    'use strict';

    // Ocean's toolbar replaces window.jQuery after load; keep the copy that owns the dialog widget.
    const pageJQuery = window.jQuery;

    let settings = null;
    let hrmDetachPending = false;

    async function withHrmDetachControls(operation) {
        if (hrmDetachPending) return;
        hrmDetachPending = true;
        const controls = Array.from(document.querySelectorAll('.remove-unavailable-hrm, #removeUnavailableHrm'))
            .filter((control) => !control.disabled);
        controls.forEach((control) => { control.disabled = true; });
        try {
            await operation();
        } finally {
            controls.forEach((control) => { control.disabled = false; });
            hrmDetachPending = false;
        }
    }

    function detachUnavailableHrm(button) {
        if (!button || button.disabled) return;
        return withHrmDetachControls(async () => {
            const result = button.parentElement.querySelector('.hrm-detach-result');
            const version = document.querySelector('#EctConsultationFormRequest2Form input[name="consultationVersion"]');
            try {
                const response = await carlosPage.send(settings.detachHrmUrl, {
                    requestId: button.dataset.request,
                    associationId: button.dataset.association,
                    consultationVersion: version ? version.value : ''
                });
                if (response.status !== 204) throw new Error('Detach refused');
                await response.text();
                const updated = response.headers.get('X-Consultation-Version');
                if (updated && version) version.value = updated;
                button.closest('tr').remove();
                if (!document.querySelector('.remove-unavailable-hrm')) {
                    document.querySelectorAll('#consultAttachmentsNotIncluded li[data-hrm-omission="true"]')
                        .forEach((row) => row.remove());
                    const notice = document.getElementById('consultAttachmentsNotIncluded');
                    if (notice && !notice.querySelector('li')) notice.remove();
                }
            } catch (_error) {
                if (result) result.textContent = settings.messages.hrmDetachFailed;
            }
        });
    }

    function removeUnavailableHrmAttachments(button) {
        if (!button || button.disabled || hrmDetachPending) return;
        const form = document.getElementById('EctConsultationFormRequest2Form');
        if (!window.confirm(settings.messages.removeHrmConfirm)) return;
        return withHrmDetachControls(async () => {
            const status = document.getElementById('removeUnavailableHrmStatus');
            try {
                const version = form.querySelector('input[name="consultationVersion"]');
                const response = await carlosPage.send(settings.removeUnavailableHrmUrl, {
                    selection: button.dataset.selection,
                    consultationVersion: version ? version.value : ''
                });
                const payload = await response.json();
                if (!payload.success) throw new Error('Unconfirmed detach');
                const refreshed = response.headers.get('X-Consultation-Version');
                if (refreshed && version) version.value = refreshed;
                button.hidden = true;
                if (status) status.textContent = settings.messages.removeHrmDone;
            } catch (_error) {
                if (status) status.textContent = settings.messages.removeHrmFailed;
            }
        });
    }

    function addFormIfNotFound(formInput, demographicNo, delegate) {
        const jQuery = pageJQuery;
        const checkboxName = formInput.getAttribute('name');
        const formValue = formInput.getAttribute('value');
        const formId = 'formNo' + formValue;
        const entryRow = document.getElementById('entry_' + formId);
        const formName = entryRow ? entryRow.getAttribute('data-formName') : '';
        const formDate = entryRow ? entryRow.getAttribute('data-formDate') : '';

        const checkbox = jQuery('<input>', {
            class: 'form_check',
            type: 'checkbox',
            name: checkboxName,
            id: formId,
            value: formValue,
            title: formName
        });

        const label = jQuery('<label>', {
            for: formId,
            text: settings.messages.notLatestVersionPrefix + formName + ' ' + formDate
        });

        const previewButton = jQuery('<button>', {
            class: 'preview-button',
            type: 'button',
            text: settings.messages.previewButtonLabel,
            title: settings.messages.previewButtonLabel
        }).on('click', function () {
            const formPreview = 'previewEncounterForm?formId=' + encodeURIComponent(formValue)
                + '&formName=' + encodeURIComponent(formName)
                + '&demographicNo=' + encodeURIComponent(demographicNo);
            if (typeof window.getPdf === 'function') {
                window.getPdf('FORM', formValue, formPreview);
            }
        });

        const newLiFormElement = jQuery('<li>', { class: 'form' })
            .append(checkbox)
            .append(label)
            .append(previewButton);
        jQuery('#formList').find('.selectAllHeading').after(newLiFormElement);
        return jQuery('#attachDocumentsForm').find(delegate);
    }

    function openAttachmentsDialog(trigger) {
        const jQuery = pageJQuery;
        const $mainForm = jQuery('#EctConsultationFormRequest2Form');
        const title = trigger.getAttribute('title') || '';
        const poload = trigger.dataset.poload;
        if (!poload) return;

        jQuery('#attachDocumentDisplay').load(poload, function (_response, status) {
            if (status === 'success') {
                $mainForm.find('.delegateAttachment').each(function (_index, data) {
                    const delegate = '#' + this.id.split('_')[1];
                    let element = jQuery('#attachDocumentsForm').find(delegate);
                    if (element.length === 0) {
                        if (delegate.startsWith('#formNo')) {
                            element = addFormIfNotFound(data, settings.demographicNo, delegate);
                        } else {
                            return;
                        }
                    }
                    const elementClassType = (element.attr('class') || '').split('_')[0];
                    element.attr('checked', true).attr('class', elementClassType + '_pre_check');

                    if (element.attr('data-version') && typeof window.expandLabVersionList === 'function') {
                        window.expandLabVersionList(element.parent().parent().parent().find('.collapse-arrow'));
                    }
                });

                if (settings.disableFields === true) {
                    jQuery("#formList input[type='checkbox']").prop('disabled', true);
                }
            }
        }).dialog({
            title: title,
            modal: true,
            closeText: settings.messages.saveAndClose,
            height: 'auto',
            width: 'auto',
            resizable: true,
            open: function () {
                jQuery(this).parent().css({ top: 0, left: 0 });
                const closeBtn = jQuery(this).parent().find('.ui-dialog-titlebar-close');
                closeBtn.removeClass('ui-button-icon-only');
                closeBtn.addClass('save-and-close-button');
                closeBtn.text(settings.messages.saveAndClose);
            },
            beforeClose: function () {
                jQuery('#attachDocumentsForm').find(
                    ".document_check:checked:not(input[disabled='disabled']), "
                    + ".lab_check:checked:not(input[disabled='disabled']), "
                    + ".form_check:checked:not(input[disabled='disabled']), "
                    + ".eForm_check:checked:not(input[disabled='disabled']), "
                    + ".hrm_check:checked:not(input[disabled='disabled'])"
                ).each(function () {
                    const element = jQuery(this);
                    const rowId = 'entry_' + element.attr('id');
                    if ($mainForm.find('#' + rowId).length > 0) {
                        return;
                    }
                    const input = jQuery('<input />', {
                        type: 'hidden',
                        name: element.attr('name'),
                        value: element.attr('name') === 'labNo'
                            ? element.attr('data-lab-type') + ':' + element.val()
                            : element.val(),
                        id: 'delegate_' + element.attr('id'),
                        class: 'delegateAttachment'
                    });
                    const row = jQuery('<tr>', { id: rowId });
                    const column = jQuery('<td>');
                    let target = '#attachedDocumentsTable';
                    if (element.hasClass('lab_check')) {
                        target = '#attachedLabsTable';
                    } else if (element.hasClass('eForm_check')) {
                        target = '#attachedEFormsTable';
                    } else if (element.hasClass('form_check')) {
                        target = '#attachedFormsTable';
                    } else if (element.hasClass('hrm_check')) {
                        target = '#attachedHRMDocumentsTable';
                    }
                    column.text(element.attr('title') || '');
                    column.append(input);
                    row.append(column);
                    $mainForm.find(target).append(row);
                });

                jQuery('#attachDocumentsForm').find(
                    ".document_pre_check:not(input[disabled='disabled']), "
                    + ".lab_pre_check:not(input[disabled='disabled']), "
                    + ".form_pre_check:not(input[disabled='disabled']), "
                    + ".eForm_pre_check:not(input[disabled='disabled']), "
                    + ".hrm_pre_check:not(input[disabled='disabled'])"
                ).each(function () {
                    const checkedElement = jQuery(this);
                    if (!checkedElement.is(':checked')) {
                        const checkedElementClass = checkedElement.attr('class') || '';
                        $mainForm.find('#entry_' + checkedElement.attr('id')).remove();
                        checkedElement.attr('class', checkedElementClass.split('_')[0] + '_check');
                    }
                });

                const isOceanEReferral = document.getElementById('isOceanEReferral');
                if (settings.canWriteConsult && isOceanEReferral !== null
                        && isOceanEReferral.value.toLowerCase() === 'true'
                        && typeof window.attachOceanAttachments === 'function') {
                    window.attachOceanAttachments();
                }
            }
        });
    }

    function applyRetryAttachments(retry) {
        if (!retry) return;
        const form = document.getElementById('EctConsultationFormRequest2Form');
        if (!form) return;

        (retry.groups || []).forEach((group) => {
            const values = group.values || [];
            form.querySelectorAll('input[name="' + group.field + '"]').forEach((input) => {
                if (values.indexOf(input.value) < 0) input.closest('tr').remove();
            });
            values.forEach((value) => {
                const exists = Array.from(form.querySelectorAll('input[name="' + group.field + '"]'))
                    .some((input) => input.value === value);
                if (exists) return;
                const key = group.field + String(value).replace(':', '');
                const table = document.getElementById(group.tableId);
                if (!table) return;
                const row = table.insertRow();
                row.id = 'entry_' + key;
                const cell = row.insertCell();
                cell.textContent = group.label + ' ' + value;
                const input = document.createElement('input');
                input.type = 'hidden';
                input.name = group.field;
                input.value = value;
                input.id = 'delegate_' + key;
                input.className = 'delegateAttachment';
                cell.appendChild(input);
            });
        });

        const title = document.getElementById('ext_letterheadTitle');
        if (title) title.checked = Boolean(retry.extLetterheadTitleChecked);
        const willBook = document.getElementById('patientWillBook');
        if (willBook) willBook.checked = Boolean(retry.patientWillBookChecked);
    }

    carlosPage.start('consultation.attachments', () => {
        const root = document.getElementById('consultationFormRoot');
        if (!root) return;
        settings = JSON.parse(root.dataset.settings);
        applyRetryAttachments(settings.retryAttachments);
    });

    carlosPage.on('click', {
        'consultation.openAttachments': (trigger, event) => {
            event.preventDefault();
            openAttachmentsDialog(trigger);
        },
        'consultation.removeRow': (button) => {
            const row = button.closest('tr');
            if (row) row.remove();
        },
        'consultation.detachUnavailableHrm': (button, event) => {
            event.preventDefault();
            detachUnavailableHrm(button);
        },
        'consultation.removeUnavailableHrm': (button) => {
            removeUnavailableHrmAttachments(button);
        }
    });
}());
