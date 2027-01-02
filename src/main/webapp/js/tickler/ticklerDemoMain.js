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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = {
        contextPath: '',
        parentAjaxId: '',
        updateParent: 'false',
        noteGetUrl: '',
        noteSaveUrl: '',
        confirmDeleteText: '',
        noteSaveFailedText: '',
        completeAction: 'CompletePatientTicklers',
        deleteAction: 'DeletePatientTicklers'
    };

    function notifyOpener() {
        const opener = carlosPage.opener();
        if (!opener || settings.updateParent !== 'true') {
            return;
        }
        if (settings.parentAjaxId !== '') {
            const encForm = opener.document.forms.encForm;
            if (encForm && encForm.elements.reloadDiv) {
                encForm.elements.reloadDiv.value = settings.parentAjaxId;
            }
            opener.updateNeeded = true;
        } else {
            opener.location.reload();
        }
    }

    function setAllBoxes(checked) {
        const form = document.ticklerform;
        if (!form) {
            return;
        }
        for (const el of form.elements) {
            if (el.name === 'checkbox') {
                el.checked = checked;
            }
        }
    }

    function confirmDeleteSelected() {
        const form = document.ticklerform;
        if (!form) {
            return true;
        }
        for (const el of form.elements) {
            if (el.name === 'checkbox' && el.checked) {
                return confirm(settings.confirmDeleteText);
            }
        }
        return true;
    }

    async function openNoteDialog(demographicNo, ticklerNo) {
        document.getElementById('tickler_note_demographicNo').value = demographicNo;
        document.getElementById('tickler_note_ticklerNo').value = ticklerNo;
        resetTicklerNoteFields();

        try {
            const url = settings.noteGetUrl + '?ticklerNo=' + encodeURIComponent(ticklerNo);
            const data = await (await carlosPage.get(url)).json();
            applyTicklerNoteFields(data, settings.contextPath);
        } catch (error) {
            alert(error.message || settings.noteSaveFailedText);
        }
        jQuery('#note-form').dialog('open');
    }

    async function saveNoteDialog() {
        const showFailure = function () {
            alert(settings.noteSaveFailedText);
        };
        try {
            await carlosPage.send(settings.noteSaveUrl, {
                noteId: document.getElementById('tickler_note_noteId').value,
                value: document.getElementById('tickler_note').value,
                demographicNo: document.getElementById('tickler_note_demographicNo').value,
                ticklerNo: document.getElementById('tickler_note_ticklerNo').value
            });
            jQuery('#note-form').dialog('close');
        } catch (error) {
            if (error && error.status === 409) {
                reloadTicklerNoteAfterConflict(settings.contextPath, showFailure);
            } else {
                showFailure();
            }
        }
    }

    // Called by appointmentEditConflict.jsp, appointmentaddrecordprint.jsp, and appointmenteditrepeatbooking.jsp.
    window.refresh = function () {
        window.location.reload();
    };

    carlosPage.start('tickler.demoMain', function (root) {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        jQuery('#note-form').dialog({
            autoOpen: false,
            height: 340,
            width: 450,
            modal: true
        });
        notifyOpener();
    });

    carlosPage.on('click', {
        'tickler.openDatePicker': function (button) {
            window.open(button.dataset.url, '', 'width=300,height=300');
        },
        'tickler.createReport': function (button) {
            if (button.form && button.form.elements.Submit) {
                button.form.elements.Submit.value = 'Create Report';
            }
        },
        'tickler.checkAll': function () {
            setAllBoxes(true);
        },
        'tickler.clearAll': function () {
            setAllBoxes(false);
        },
        'tickler.openPopup': function (button) {
            const [width, height] = (button.dataset.windowSize || '600x400').split('x');
            const props = 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
            const popup = window.open(button.dataset.url, 'attachment', props);
            if (popup && popup.opener == null) {
                popup.opener = window;
            }
        },
        'tickler.completeSelected': function () {
            const form = document.forms.ticklerform;
            form.action = settings.completeAction;
            form.submit();
        },
        'tickler.deleteSelected': function () {
            if (!confirmDeleteSelected()) {
                return;
            }
            const form = document.forms.ticklerform;
            form.action = settings.deleteAction;
            form.submit();
        },
        'tickler.openNote': function (button) {
            openNoteDialog(button.dataset.demographicNo, button.dataset.ticklerNo);
        },
        'tickler.saveNote': function () {
            saveNoteDialog();
        },
        'tickler.closeNote': function () {
            jQuery('#note-form').dialog('close');
        },
        'tickler.openNoteHistory': function (link, event) {
            event.preventDefault();
            const url = link.dataset.historyUrl;
            if (url) {
                window.open(url);
            }
        }
    });

    carlosPage.on('submit', {
        'tickler.blockImplicitSubmit': function (_form, event) {
            event.preventDefault();
        }
    });
}());
