/**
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
 * Modifications by CARLOS Contributors, 2026: derived from DisplayWaitingList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let setupUrl = '';
    let editNameUrl = '';
    let updateUrl = '';
    let removeUrl = '';
    let flipViewUrl = '';
    let originalPage = '';
    let apptWindowName = '';
    let confirmRemoveMessage = '';
    let otherRowsMessage = '';
    let noteMaxLength = 255;
    let noteLimitMessage = '';
    let rowCount = 0;

    function goToPage() {
        var form = document.forms[0];
        var waitingListId = form.selectedWL.options[form.selectedWL.selectedIndex].value;
        form.waitingListId.value = waitingListId;
        window.location = setupUrl + '?waitingListId=' + encodeURIComponent(waitingListId);
    }

    function popupEditWlNamePage() {
        var form = document.forms[0];
        var waitingListId = form.selectedWL.options[form.selectedWL.selectedIndex].value;
        form.waitingListId.value = waitingListId;
        popupDemographicPage(editNameUrl + '?waitingListId=' + encodeURIComponent(waitingListId));
    }

    function popupDemographicPage(varpage) {
        var page = '' + varpage;
        var windowprops = 'height=660,width=1000,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        var popup = window.open(page, 'studydemo', windowprops);
        if (popup != null && popup.opener == null) {
            popup.opener = self;
        }
    }

    function setParameters(thisObj) {
        var thisObjName = thisObj.name;
        var indexNum1 = thisObjName.indexOf('[');
        var indexNum2 = thisObjName.indexOf(']');

        var wlCount = 0;
        if (indexNum1 > 0) {
            wlCount = thisObjName.substring(indexNum1 + 1, indexNum2);
        }
        document.forms[0].demographicNumSelected.value = 'waitingListBean[' + wlCount + '].demographicNo';
        document.forms[0].wlNoteSelected.value = 'waitingListBean[' + wlCount + '].note';
        document.forms[0].onListSinceSelected.value = 'waitingListBean[' + wlCount + '].onListSince';
    }

    function popupPage(ctr, demographicNo, startDate, vheight, vwidth, varpage) {
        var providerSelect = rowCount > 1
            ? document.forms[0].selectedProvider[ctr]
            : document.forms[0].selectedProvider;
        var selected = providerSelect.options[providerSelect.selectedIndex].value;
        var page = varpage
            + '&provider_no=' + encodeURIComponent(selected)
            + '&startDate=' + encodeURIComponent(startDate)
            + '&demographic_no=' + encodeURIComponent(demographicNo);
        var windowprops = 'height=' + vheight + ',width=' + vwidth + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        var popup = window.open(page, apptWindowName, windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    function waitingListNoteFits(field) {
        var submitted = (field.value || '').replace(/\r?\n/g, '\r\n');
        var fits = Array.from(submitted).length <= noteMaxLength;
        field.setCustomValidity(fits ? '' : noteLimitMessage);
        return fits;
    }

    function waitingListRowChanged(note) {
        var date = document.getElementById(note.id.replace('waitingListNote_', 'waitingListOnListSince_'));
        return note.value !== note.defaultValue || date.value !== date.defaultValue
            || note.getAttribute('aria-invalid') === 'true';
    }

    function updateWaitingList(waitingListId, ctr) {
        var selectedNote = document.getElementById('waitingListNote_' + ctr);
        var changed = waitingListRowChanged(selectedNote);
        if (changed && !waitingListNoteFits(selectedNote)) {
            selectedNote.reportValidity();
            return;
        }
        var notes = document.querySelectorAll('textarea[id^="waitingListNote_"]');
        var otherChanged = Array.from(notes).some(function (note) {
            return note !== selectedNote && waitingListRowChanged(note);
        });
        if (otherChanged && !window.confirm(otherRowsMessage)) {
            return;
        }
        document.forms[0].demographicNumSelected.value = '';
        document.forms[0].wlNoteSelected.value = '';
        document.forms[0].onListSinceSelected.value = '';
        if (changed) {
            setParameters(selectedNote);
        }
        document.forms[0].waitingListId.value = waitingListId;
        document.forms[0].action = updateUrl + '#anchor_' + ctr;
        document.forms[0].submit();
    }

    function appendCsrfToken(form) {
        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrfEl) {
            var csrfInput = document.createElement('input');
            csrfInput.type = 'hidden';
            csrfInput.name = 'CSRF-TOKEN';
            csrfInput.value = csrfEl.value;
            form.appendChild(csrfInput);
        } else {
            console.warn('CSRF token not found on page; form submission may be rejected by server.');
        }
    }

    function removePatient(demographicNo, waitingList) {
        if (!window.confirm(confirmRemoveMessage)) {
            return;
        }
        var form = document.createElement('form');
        form.method = 'post';
        form.action = removeUrl;
        form.target = 'removeWaitingList';
        var fields = {listId: waitingList, demographicNo: demographicNo};
        for (var key in fields) {
            if (!Object.prototype.hasOwnProperty.call(fields, key)) {
                continue;
            }
            var input = document.createElement('input');
            input.type = 'hidden';
            input.name = key;
            input.value = fields[key];
            form.appendChild(input);
        }
        appendCsrfToken(form);
        document.body.appendChild(form);
        window.open('', 'removeWaitingList', 'height=50,width=50,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0');
        form.submit();
        document.body.removeChild(form);
    }

    carlosPage.start('waitinglist.display', function (form) {
        setupUrl = form.dataset.setupUrl || '';
        editNameUrl = form.dataset.editNameUrl || '';
        updateUrl = form.dataset.updateUrl || '';
        removeUrl = form.dataset.removeUrl || '';
        flipViewUrl = form.dataset.flipViewUrl || '';
        originalPage = form.dataset.originalPage || '';
        apptWindowName = form.dataset.apptWindowName || '';
        confirmRemoveMessage = form.dataset.confirmRemove || '';
        otherRowsMessage = form.dataset.otherRowsMessage || '';
        noteMaxLength = Number(form.dataset.noteMax || '255');
        noteLimitMessage = (form.dataset.noteLimitMessage || '').replace('{0}', String(noteMaxLength));
        rowCount = Number(form.dataset.rowCount || '0');

        if (typeof window.resizeTo === 'function') {
            window.resizeTo(900, 400);
        }

        var notes = form.querySelectorAll('textarea[id^="waitingListNote_"]');
        for (var i = 0; i < notes.length; i++) {
            notes[i].setAttribute('maxlength', String(noteMaxLength * 2));
            notes[i].setAttribute('data-max-codepoints', String(noteMaxLength));
            notes[i].addEventListener('input', function (event) {
                waitingListNoteFits(event.target);
            });
        }
    });

    carlosPage.start('waitinglist.calendar', function (trigger) {
        if (typeof window.Calendar !== 'undefined' && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: trigger.dataset.inputField,
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: trigger.dataset.buttonId,
                singleClick: true,
                step: 1
            });
        }
    });

    carlosPage.on('click', {
        'waitinglist.goToList': function () {
            goToPage();
        },
        'waitinglist.editNames': function (_control, event) {
            event.preventDefault();
            popupEditWlNamePage();
        },
        'waitinglist.openDemographic': function (control, event) {
            event.preventDefault();
            popupDemographicPage(control.dataset.demographicUrl || '');
        },
        'waitinglist.updateRow': function (control) {
            updateWaitingList(control.dataset.listId || '', Number(control.dataset.rowIndex));
        },
        'waitinglist.makeAppointment': function (control, event) {
            event.preventDefault();
            var targetUrl = flipViewUrl + '?originalpage=' + encodeURIComponent(originalPage);
            popupPage(
                Number(control.dataset.rowIndex),
                control.dataset.patient || '',
                control.dataset.today || '',
                400,
                780,
                targetUrl
            );
        },
        'waitinglist.removePatient': function (control, event) {
            event.preventDefault();
            removePatient(control.dataset.patient || '', control.dataset.listId || '');
        }
    });
}());
