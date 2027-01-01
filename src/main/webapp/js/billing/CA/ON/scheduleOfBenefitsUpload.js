/**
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/ScheduleOfBenefitsUpload.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function checkFee(fee) {
        if (fee == null || fee.trim() === '') {
            return false;
        }
        var feeFormat = /^\d+?(\.\d{0,2})$/;
        return feeFormat.test(fee);
    }

    function checkForm(form) {
        var result = true;
        var assistantInput = document.getElementById('updateAssistantInput');
        if (assistantInput && assistantInput.style.display === 'inline') {
            if (!checkFee(document.getElementById('updateAssistantFeesValue').value)) {
                window.alert(form.dataset.invalidAssistantFee || '');
                result = false;
            }
        }
        var anaesthetistInput = document.getElementById('updateAnaesthetistInput');
        if (anaesthetistInput && anaesthetistInput.style.display === 'inline') {
            if (!checkFee(document.getElementById('updateAnaesthetistFeesValue').value)) {
                window.alert(form.dataset.invalidAnaesthetistFee || '');
                result = false;
            }
        }
        return result && displayAndDisable(form);
    }

    function toggleFeeInput(el) {
        var target = document.getElementById(el.dataset.target);
        if (target) {
            target.style.display = el.checked ? 'inline' : 'none';
        }
    }

    function displayAndDisable(form) {
        if (form && form.elements && form.elements.Submit) {
            form.elements.Submit.disabled = true;
        }
        return true;
    }

    function checkAll(formId) {
        var f = document.getElementById(formId);
        if (!f || !f.checkA) {
            return;
        }
        var val = f.checkA.checked;
        f.querySelectorAll('input[name="change"]').forEach(function (box) {
            box.checked = val;
        });
    }

    carlosPage.on('submit', {
        'billing.sobUpload.checkForm': function (form, event) {
            if (!checkForm(form)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'billing.sobUpload.toggleFeeInput': function (checkbox) {
            toggleFeeInput(checkbox);
        },
        'billing.sobUpload.checkAll': function (checkbox) {
            checkAll(checkbox.dataset.formId);
        }
    });
}());
