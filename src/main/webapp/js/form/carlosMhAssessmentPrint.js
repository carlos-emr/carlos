/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
/**
 * Print handler for formmhassessment.jsp, kept separate from carlosMentalHealthForm.js
 * so formmhassessmentprint stays scoped to the assessment page in WAF exclusions.
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'mentalHealth.print': (button, event) => {
            event.preventDefault();
            const form = button?.form || button?.closest('form') || document.forms[0];
            if (!form) {
                return;
            }
            const savedAction = form.action;
            const savedTarget = form.target;
            const submit = form.elements.namedItem('submit');
            const savedSubmitValue = submit ? submit.value : null;
            if (submit) {
                submit.value = 'print';
            }
            if (!window.carlosMentalHealthForm || window.carlosMentalHealthForm.numvalidate(form) === false) {
                if (submit && savedSubmitValue !== null) {
                    submit.value = savedSubmitValue;
                }
                return;
            }
            window.carlosMentalHealthForm.popupFixedPage(650, 850, 'provider/notice.htm');
            form.action = "form/formmhassessmentprint";
            form.target = 'planner';
            // The hidden input named "submit" shadows the form's own submit() method, so calling
            // it on the form threw and no print page was requested (#4596).
            HTMLFormElement.prototype.submit.call(form);
            // Leave the form as Save expects to find it.
            form.action = savedAction;
            form.target = savedTarget;
            if (submit && savedSubmitValue !== null) {
                submit.value = savedSubmitValue;
            }
        }
    });
}());
