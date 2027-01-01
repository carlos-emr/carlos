/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingTeleplanCorrectionWCB.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openCorrectionCodes(action, fieldId, width) {
        const field = document.getElementById(fieldId);
        if (!field || !field.form) {
            return;
        }
        const url = new URL('support/' + action, window.location.href);
        url.searchParams.set('form', field.form.name);
        url.searchParams.set('field', field.name);
        url.searchParams.set('searchStr', field.value);
        window.popup(400, Number(width), url.href, field.name);
    }

    // WorkSafeBC wants these two answers only after a Yes. The save checks the same.
    function requireAnswerAfterYes(questionId, answerId) {
        const question = document.getElementById(questionId);
        const answer = document.getElementById(answerId);
        if (!question || !answer) {
            return;
        }
        const update = function () {
            answer.required = question.value === 'Y';
        };
        question.addEventListener('change', update);
        update();
    }

    function initCalendar(inputField, button) {
        if (!window.Calendar || !document.getElementById(inputField) || !document.getElementById(button)) {
            return;
        }
        window.Calendar.setup({
            inputField: inputField,
            ifFormat: '%Y-%m-%d',
            showsTime: false,
            button: button,
            singleClick: true,
            step: 1
        });
    }

    carlosPage.start('billing.bc.wcbCorrection', function () {
        initCalendar('w_servicedate', 'hlSDate');
        initCalendar('w_doi', 'hlIDate');
        initCalendar('w_workdate', 'hlWDate');
        initCalendar('w_estimatedate', 'hlEDate');

        requireAnswerAfterYes('w_rphysician', 'w_duration');
        requireAnswerAfterYes('w_rehab', 'w_rehabtype');
    });

    carlosPage.on('click', {
        'billing.bc.wcbCorrection.codes': function (button) {
            openCorrectionCodes(button.dataset.codeAction, button.dataset.fieldId, button.dataset.width);
        }
    });
}());
