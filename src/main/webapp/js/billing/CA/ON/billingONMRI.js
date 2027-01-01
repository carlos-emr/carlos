/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONMRI.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let checkSubmitFlg = false;
    let providerBillCenterMap = {};
    let regenAction = '';
    let csrfMissingMessage = '';

    function parseJson(raw, fallback) {
        if (!raw) {
            return fallback;
        }
        try {
            return JSON.parse(raw);
        } catch (err) {
            return fallback;
        }
    }

    function recreate(diskId) {
        const confirmed = window.confirm(
            'Are you sure you want to regenerate the file? \n\n'
            + 'WARNING: This should only be performed in very specific circumstances. '
            + 'If you are unsure, consult your CARLOS administrator before using this feature.'
        );
        if (!confirmed) {
            return;
        }
        // Native submit() does not wait for CSRFGuard to observe a new form.
        // Copy the current session token before submitting this POST.
        const token = document.querySelector("form[name='form1'] input[name='CSRF-TOKEN']");
        if (!token || !token.value) {
            window.alert(csrfMissingMessage);
            return;
        }
        const form1 = document.forms.form1;
        const billCenter = form1.billcenter[form1.billcenter.selectedIndex].value;
        const useProviderMoh = form1.useProviderMOH.checked;
        const form = document.createElement('form');
        form.method = 'post';
        form.action = regenAction;
        const fields = [
            ['diskId', diskId],
            ['billcenter', billCenter],
            ['useProviderMOH', useProviderMoh],
            ['CSRF-TOKEN', token.value]
        ];
        for (const [name, value] of fields) {
            const input = document.createElement('input');
            input.type = 'hidden';
            input.name = name;
            input.value = value;
            form.appendChild(input);
        }
        document.body.appendChild(form);
        form.submit();
    }

    function setBillingCenter(providerNo) {
        const bcDropdown = document.getElementById('billcenter');
        const textToFind = providerBillCenterMap[providerNo];
        if (!bcDropdown) {
            return;
        }
        for (let i = 0; i < bcDropdown.options.length; i++) {
            if (bcDropdown.options[i].value === textToFind) {
                bcDropdown.selectedIndex = i;
                break;
            }
        }
    }

    window.carlosPage.start('billing.mri', function (root) {
        providerBillCenterMap = parseJson(root.dataset.providerBillCenters, {});
        regenAction = root.dataset.regenAction || '';
        csrfMissingMessage = root.dataset.csrfMissing || '';

        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#xml_vdate', { dateFormat: 'Y-m-d', allowInput: true });
            window.flatpickr('#xml_appointment_date', { dateFormat: 'Y-m-d', allowInput: true });
        }

        // Page is normally embedded in an iframe inside the report dashboard.
        // Guard so it still renders standalone or cross-origin safely.
        try {
            if (window.parent !== window
                && window.parent.location.origin === window.location.origin
                && typeof window.parent.resizeIframe === 'function') {
                window.parent.resizeIframe(document.documentElement.scrollHeight);
            }
        } catch (err) {
            // Ignore inaccessible parent frame.
        }
    });

    window.carlosPage.on('submit', {
        'billing.mri.checkSubmit': function (form, event) {
            if (checkSubmitFlg) {
                event.preventDefault();
                return;
            }
            checkSubmitFlg = true;
            if (form.Submit) {
                form.Submit.disabled = true;
            }
        }
    });

    window.carlosPage.on('change', {
        'billing.mri.setBillingCenter': function (select) {
            setBillingCenter(select.value);
        }
    });

    window.carlosPage.on('click', {
        'billing.mri.recreate': function (button) {
            recreate(button.dataset.diskId || '');
        }
    });
}());
