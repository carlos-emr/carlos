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
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/immunization Schedule*.jsp pages.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let editNode = '';
    let defaultProviderNo = '';

    function setCurrent(txtYear, cmbMonth, txtDay) {
        if (txtYear.value.length < 1 || txtDay.value.length < 1 || cmbMonth.selectedIndex < 1) {
            const dt = new Date();
            txtYear.value = dt.getFullYear();
            txtDay.value = dt.getDate();
            cmbMonth.selectedIndex = dt.getMonth();
        }
    }

    function changeStatus(status) {
        const frm = document.forms[0];
        if (!frm) return;

        function chgGiven(active) {
            const style = active ? 'active' : 'grey';
            frm.givenYear.className = style;
            frm.givenMonth.className = style;
            frm.givenDay.className = style;
            frm.lot.className = style;
            frm.provider.className = style;
            frm.givenYear.disabled = !active;
            frm.givenMonth.disabled = !active;
            frm.givenDay.disabled = !active;
            frm.lot.disabled = !active;
            frm.provider.disabled = !active;
        }

        function chgRefused(active) {
            const style = active ? 'active' : 'grey';
            frm.refusedYear.className = style;
            frm.refusedMonth.className = style;
            frm.refusedDay.className = style;
            frm.refusedYear.disabled = !active;
            frm.refusedMonth.disabled = !active;
            frm.refusedDay.disabled = !active;
        }

        switch (status) {
            case 1:
                chgGiven(true);
                chgRefused(false);
                setCurrent(frm.givenYear, frm.givenMonth, frm.givenDay);
                if (frm.provider.value < 1) {
                    frm.provider.value = defaultProviderNo;
                }
                frm.lot.focus();
                break;
            case 2:
                chgGiven(false);
                chgRefused(true);
                setCurrent(frm.refusedYear, frm.refusedMonth, frm.refusedDay);
                frm.refusedYear.focus();
                break;
            default:
                chgGiven(false);
                chgRefused(false);
        }
    }

    function setHiddenDate(txtHidden, txtYear, cmbMonth, txtDay) {
        try {
            const y = txtYear.value;
            const m = cmbMonth.selectedIndex;
            const d = txtDay.value;
            const dt = new Date(y, m, d);
            txtHidden.value = dt.getFullYear() + '/' + (dt.getMonth() + 1) + '/' + dt.getDate();
            return true;
        } catch {
            window.alert('Invalid date. Please fix the value and resubmit.');
            return false;
        }
    }

    function parseHiddenDate(txtHidden, txtYear, cmbMonth, txtDay) {
        try {
            const dt = new Date(txtHidden.value);
            const y = dt.getFullYear();
            const m = dt.getMonth();
            const d = dt.getDate();
            if (isNaN(y) || isNaN(m) || isNaN(d)) {
                throw new Error('Invalid date');
            }
            txtYear.value = y;
            txtDay.value = d;
            cmbMonth.selectedIndex = m;
        } catch {
            txtHidden.value = '';
            txtYear.value = '';
            cmbMonth.selectedIndex = 0;
            txtDay.value = '';
        }
    }

    function loadEditPage() {
        const openerWindow = carlosPage.opener();
        const editFrm = document.forms[0];
        if (!openerWindow || !openerWindow.document || !openerWindow.document.forms.length || !editFrm) {
            return;
        }
        const frm = openerWindow.document.forms[0];
        const readField = (suffix) => {
            const field = (frm.elements && frm.elements[editNode + suffix])
                || openerWindow.document.getElementById(editNode + suffix);
            return field ? field.value : '';
        };
        const vGivenDate = readField('_givenDate');
        const vLot = readField('_lot');
        const vProvider = readField('_provider');
        const vRefusedDate = readField('_refusedDate');
        const vComments = readField('_comments');

        if (vGivenDate.length > 0) {
            editFrm.chkStatus[1].click();
            editFrm.givenDate.value = vGivenDate;
            editFrm.lot.value = vLot;
            editFrm.provider.value = vProvider;
            editFrm.refusedDate.value = '';
        } else if (vRefusedDate.length > 0) {
            editFrm.chkStatus[2].click();
            editFrm.refusedDate.value = vRefusedDate;
            editFrm.givenDate.value = '';
            editFrm.lot.value = '';
            editFrm.provider.value = '';
        } else {
            editFrm.chkStatus[0].click();
            editFrm.givenDate.value = '';
            editFrm.lot.value = '';
            editFrm.provider.value = '';
            editFrm.refusedDate.value = '';
        }

        parseHiddenDate(editFrm.givenDate, editFrm.givenYear, editFrm.givenMonth, editFrm.givenDay);
        parseHiddenDate(editFrm.refusedDate, editFrm.refusedYear, editFrm.refusedMonth, editFrm.refusedDay);
        editFrm.comments.value = vComments;
    }

    function saveClose() {
        const frm = document.forms[0];
        if (!frm) return;
        let vGivenDate = '';
        let vRefusedDate = '';
        let vLot = '';
        let vProvider = '';
        const vComments = frm.comments.value;

        if (frm.chkStatus[1].checked) {
            setHiddenDate(frm.givenDate, frm.givenYear, frm.givenMonth, frm.givenDay);
            vGivenDate = frm.givenDate.value;
            vLot = frm.lot.value;
            vProvider = frm.provider.value;
        } else if (frm.chkStatus[2].checked) {
            setHiddenDate(frm.refusedDate, frm.refusedYear, frm.refusedMonth, frm.refusedDay);
            vRefusedDate = frm.refusedDate.value;
        }

        const openerWindow = carlosPage.opener();
        if (openerWindow && typeof openerWindow.returnEdit === 'function') {
            openerWindow.returnEdit(editNode, vGivenDate, vRefusedDate, vLot, vProvider, vComments);
        }
        window.close();
    }

    carlosPage.start('encounter.immunization.schedule', (root) => {
        const refusedLabel = root.dataset.refusedLabel || 'Refused';
        window.returnEdit = function (nodeName, givenDate, refusedDate, lot, provider, comments) {
            const frm = document.forms[0];
            let label = '';
            if (givenDate !== '') {
                label = givenDate;
            } else if (refusedDate !== '') {
                label = refusedLabel + ' ' + refusedDate;
            }
            const labelEl = document.getElementById(nodeName + '_label');
            if (labelEl) {
                labelEl.textContent = label;
            }
            const setField = function (suffix, val) {
                if (frm && frm.elements && frm.elements[nodeName + suffix]) {
                    frm.elements[nodeName + suffix].value = val;
                }
            };
            setField('_givenDate', givenDate);
            setField('_refusedDate', refusedDate);
            setField('_lot', lot);
            setField('_provider', provider);
            setField('_comments', comments);
        };
    });

    carlosPage.start('encounter.immunization.edit', (root) => {
        editNode = root.dataset.node || '';
        defaultProviderNo = root.dataset.defaultProvider || '';
        loadEditPage();
    });

    carlosPage.on('click', {
        'encounter.immunization.save': (btn) => {
            if (btn.form) btn.form.submit();
        },
        'encounter.immunization.navigate': (btn) => {
            const target = btn.dataset.targetUrl;
            if (!target) return;
            const resolved = new URL(target, window.location.href);
            if (resolved.origin !== window.location.origin
                    || (resolved.protocol !== 'http:' && resolved.protocol !== 'https:')) {
                return;
            }
            window.location.href = resolved.href;
        },
        'encounter.immunization.close': (_el, event) => {
            event.preventDefault();
            window.close();
        },
        'encounter.immunization.back': (_el, event) => {
            event.preventDefault();
            window.history.back();
        },
        'encounter.immunization.toggleSet': (chk) => {
            const tbl = document.getElementById(chk.dataset.targetId);
            if (tbl) tbl.style.display = chk.checked ? '' : 'none';
        },
        'encounter.immunization.toggleSetName': (link, event) => {
            event.preventDefault();
            const chk = document.getElementById(link.dataset.checkboxId);
            const tbl = document.getElementById(link.dataset.targetId);
            if (!chk || !tbl) return;
            chk.checked = !chk.checked;
            tbl.style.display = chk.checked ? '' : 'none';
        },
        'encounter.immunization.mutateSet': (link, event) => {
            event.preventDefault();
            if (!window.confirm(link.dataset.confirmMessage || '')) return;
            const form = document.getElementById('scheduleMutationForm');
            if (!form) return;
            const action = link.dataset.mutationKind === 'restore'
                ? form.dataset.restoreAction
                : form.dataset.deleteAction;
            if (!action) return;
            form.action = action;
            form.elements.namedItem('tblSet').value = link.dataset.setIndex || '';
            form.submit();
        },
        'encounter.immunization.editDose': (btn, event) => {
            event.preventDefault();
            const root = document.querySelector('[data-start="encounter.immunization.schedule"]');
            if (!root) return;
            const nodeName = btn.dataset.nodeName || '';
            const colName = btn.dataset.colName || '';
            const baseUrl = root.dataset.editBaseUrl || '';
            const demoNo = root.dataset.demoNo || '';
            const url = baseUrl + '?node=' + encodeURIComponent(nodeName)
                + '&name=' + encodeURIComponent(colName)
                + '&demographic_no=' + encodeURIComponent(demoNo);
            const windowprops = 'height=443,width=630,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
            window.open(url, root.dataset.recordImmTitle || 'RecordImmunization', windowprops);
        },
        'encounter.immunization.changeStatus': (radio) => {
            changeStatus(Number(radio.dataset.status));
        },
        'encounter.immunization.selectStatus': (span) => {
            const idx = Number(span.dataset.status);
            const frm = document.forms[0];
            if (frm && frm.chkStatus && frm.chkStatus[idx]) {
                frm.chkStatus[idx].click();
            }
        },
        'encounter.immunization.saveEdit': () => {
            saveClose();
        }
    });
}());
