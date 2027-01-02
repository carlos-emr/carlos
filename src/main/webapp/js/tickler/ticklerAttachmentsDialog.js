/*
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Ported from the openo-beta/Open-O tickler attachment component
 * (PR #2491, Sebastian Ibanez) and adapted for CARLOS.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = {chooseUrl: '', saveAndCloseText: '', selectPatientText: ''};

    function updateAssigneeWarning() {
        const $form = jQuery('form[name="serviceform"]');
        const $panel = $form.find('.tickler-attachments');
        const assignee = $form.find('[name="assignedToProviders"], [name="task_assigned_to"]').first().val();
        const sender = $panel.attr('data-current-provider');
        $panel.find('#attachmentAssigneeWarning').toggle(
            $panel.find('#attachmentNames li').length > 0 && Boolean(assignee) && assignee !== sender);
    }

    function openPickerDialog(triggerEl) {
        const $form = jQuery('form[name="serviceform"]');
        const trigger = jQuery(triggerEl);
        // The Edit window knows its patient; the Add window may pick one after the page
        // loaded, so its own hidden demographic_no input is authoritative at click time.
        const demographicNo = trigger.data('demographicNo') || $form.find('input[name="demographic_no"]').val();
        if (!demographicNo) {
            alert(settings.selectPatientText);
            return;
        }
        const poload = settings.chooseUrl + encodeURIComponent(demographicNo);
        // Only a picker that actually rendered may replace the form's selection: closing a
        // dialog whose load failed (or is still in flight) must not detach anything.
        let pickerLoaded = false;

        jQuery('#attachDocumentDisplay').load(poload, function (_response, status) {
            if (status !== 'success' || jQuery('#attachDocumentsForm').length === 0) {
                return;
            }
            pickerLoaded = true;
            // Pre-check the picker for everything already on the form. Unlisted items stay untouched.
            $form.find('.delegateAttachment').removeAttr('data-unlisted');
            jQuery('#attachmentNames li.unlisted').removeClass('unlisted');
            $form.find('.delegateAttachment').each(function () {
                const pickerId = jQuery(this).attr('data-picker-id') || (this.name + this.value);
                const element = jQuery('#attachDocumentsForm').find('#' + jQuery.escapeSelector(pickerId));
                if (element.length === 0) {
                    jQuery(this).attr('data-unlisted', '1');
                    jQuery('#attachmentNames li[data-delegate-id="' + jQuery.escapeSelector(this.id) + '"]').addClass('unlisted');
                    return;
                }
                element.prop('checked', true);
                if (element.attr('data-version') && typeof expandLabVersionList === 'function') {
                    expandLabVersionList(element.closest('.lab, .hrm').find('.collapse-arrow'));
                }
            });
        }).dialog({
            title: trigger.attr('title'),
            modal: true,
            closeText: settings.saveAndCloseText,
            height: 'auto',
            width: 'auto',
            resizable: true,
            open: function () {
                jQuery(this).parent().css({top: 0, left: 0});
                const closeBtn = jQuery(this).parent().find('.ui-dialog-titlebar-close');
                closeBtn.removeClass('ui-button-icon-only');
                closeBtn.addClass('save-and-close-button');
                closeBtn.text(settings.saveAndCloseText);
            },
            beforeClose: function () {
                if (!pickerLoaded) {
                    return;
                }
                $form.find('.delegateAttachment:not([data-unlisted])').remove();
                jQuery('#attachmentNames ul li:not(.restricted):not(.unlisted)').remove();
                jQuery('#attachDocumentsForm')
                    .find('.document_check:checked, .lab_check:checked, .form_check:checked, .eForm_check:checked, .hrm_check:checked')
                    .not('[disabled]')
                    .each(function () {
                        const element = jQuery(this);
                        const labType = element.attr('data-lab-type');
                        const value = element.hasClass('lab_check') && labType
                            ? labType + ':' + element.val()
                            : element.val();
                        jQuery('<input />', {
                            type: 'hidden',
                            name: element.attr('name'),
                            value: value,
                            'data-picker-id': element.attr('id'),
                            id: 'delegate_' + element.attr('id'),
                            'class': 'delegateAttachment'
                        }).appendTo($form.find('.tickler-attachments'));
                        jQuery('<li>', {'data-delegate-id': 'delegate_' + element.attr('id')})
                            .text(element.attr('title')).appendTo('#attachmentNames_' + element.attr('name'));
                    });
                jQuery('#attachmentNames .attachment-group').each(function () {
                    jQuery(this).toggle(jQuery(this).find('li').length > 0);
                });
                jQuery('#attachmentCount').text(jQuery('#attachmentNames li').length);
                jQuery('#attachmentsSubmitted').val('1');
                updateAssigneeWarning();
            }
        });
    }

    carlosPage.start('tickler.attachmentsDialog', function (host) {
        if (host.dataset.settings) {
            settings = JSON.parse(host.dataset.settings);
        }
        // Switching the site replaces the assignee options without a change event on them.
        jQuery(document).on('change', '[name="assignedToProviders"], [name="task_assigned_to"], #site', updateAssigneeWarning);
        updateAssigneeWarning();
    });

    carlosPage.on('click', {
        'tickler.manageAttachments': function (button) {
            openPickerDialog(button);
        }
    });
}());
