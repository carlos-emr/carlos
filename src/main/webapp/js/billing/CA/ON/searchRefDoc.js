/**
 * Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/searchRefDoc.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = null;

    function setOpenerField(opener, slot, value) {
        if (!slot || !slot.fieldId) {
            return false;
        }
        const form = opener && opener.document && opener.document.forms
            && opener.document.forms[Number(slot.formIdx)];
        const element = form && form.elements && form.elements[slot.fieldId];
        if (!element) {
            return false;
        }
        element.value = value;
        return true;
    }

    function transferTwoFields(data1, data2) {
        const opener = carlosPage.opener();
        if (opener && settings) {
            if (settings.showTypeInData2) {
                setOpenerField(opener, settings.fld1, data1);
                setOpenerField(opener, settings.fld2, data2);
            } else if (settings.showTypeInData2Param2Only) {
                setOpenerField(opener, settings.fld2, data2);
            }
        }
        window.close();
    }

    function transferReferralDetails(billno, toname, toaddress, tophone, tofax) {
        // The structured editor records one selection without direct assignments to named inputs.
        if (new URL(window.location.href).searchParams.get('nativeReferral') === '1') {
            try {
                const opener = carlosPage.opener();
                if (opener && typeof opener.receiveNativeReferral === 'function'
                        && opener.receiveNativeReferral(window, [billno, toname, toaddress, tophone, tofax])) {
                    window.close();
                    return;
                }
            } catch {
                // The editor was closed or navigated while the picker was open.
            }
            window.alert('Cannot transfer the referral. Check the recipient and referral details, then reopen the search.');
            return;
        }
        const opener = carlosPage.opener();
        let fieldsSet = false;
        if (settings && opener) {
            const mappings = [
                [settings.fld1, billno],
                [settings.fld3, toname],
                [settings.fld4, toaddress],
                [settings.fld5, tophone],
                [settings.fld6, tofax]
            ];
            for (const [slot, value] of mappings) {
                if (setOpenerField(opener, slot, value)) {
                    fieldsSet = true;
                }
            }
        }
        if (!fieldsSet) {
            window.alert('Error: Unable to transfer referral doctor data to the billing form. Please close this window and try again.');
            return;
        }
        window.close();
    }

    function pickSpecialist(row) {
        if (!settings) {
            return;
        }
        const billno = row.dataset.referralNo || '';
        if (settings.showTypeInData2 || settings.showTypeInData2Param2Only) {
            transferTwoFields(billno, row.dataset.twoFieldName || '');
            return;
        }
        transferReferralDetails(
            billno,
            row.dataset.toName || '',
            row.dataset.address || '',
            row.dataset.phone || '',
            row.dataset.fax || ''
        );
    }

    carlosPage.start('billing.searchRefDoc', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');
        const allLabel = root.dataset.allLabel || 'All';
        const languageUrl = root.dataset.languageUrl || '';
        if (window.jQuery && window.jQuery.fn && window.jQuery.fn.DataTable) {
            window.jQuery('#tblDocs').DataTable({
                lengthMenu: [[10, 25, 50, -1], [10, 25, 50, allLabel]],
                order: [],
                language: languageUrl ? {url: languageUrl} : {}
            });
        }
    });

    carlosPage.on('click', {
        'billing.searchRefDoc.pick': (row) => pickSpecialist(row),
        'billing.searchRefDoc.showAll': () => {
            const url = new URL(window.location.href);
            url.searchParams.delete('keyword');
            window.location.assign(url.toString());
        }
    });

    carlosPage.on('keydown', {
        'billing.searchRefDoc.pickKey': (row, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                pickSpecialist(row);
            }
        }
    });
}());
