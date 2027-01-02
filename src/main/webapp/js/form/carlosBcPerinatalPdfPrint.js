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
 * PDF print handler for BC Labour and Birth Summary (2003 and 2008) and
 * BC Health Passport (pages 1 and 2), kept separate from carlosBcPerinatalOther.js
 * so createpdf stays scoped to forms that actually print to PDF in WAF exclusions.
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'bcPerinatal.printPdf': (control, event) => {
            const form = control.form || control.closest('form') || document.forms[0];
            if (!form) {
                return;
            }
            const printMode = form.dataset.printMode || 'window';
            if (printMode === 'window') {
                event.preventDefault();
                window.print();
                return;
            }
            const submitField = form.elements.submit;
            const savedSubmitValue = submitField ? submitField.value : null;
            if (submitField) {
                submitField.value = printMode === 'bchp' ? 'printAll' : 'print';
            }
            if (!window.carlosBcPerinatalOther || !window.carlosBcPerinatalOther.checkAllDates(form)) {
                if (submitField && savedSubmitValue !== null) {
                    submitField.value = savedSubmitValue;
                }
                event.preventDefault();
                return;
            }
            if (printMode === 'birthsummo') {
                form.action = 'form/createpdf?__title=British+Columbia+Labour+and+Birth+Summary+Record&__cfgfile=bclbPrintCfgPg1&__template=bcbirthsummary';
            } else if (printMode === 'birthsummo2008') {
                form.action = 'form/createpdf?__title=British+Columbia+Labour+and+Birth+Summary+Record+2008&__cfgfile=bclb2008PrintCfgPg1&__template=bcbirthsummary2008';
            } else if (printMode === 'bchp') {
                form.action = 'form/createpdf?__title=British+Columbia+Health+Passport&__cfgfile=bchpPrintCfgPg1&__cfgfile=bchpPrintCfgPg2&__template=bchp';
            }
            form.target = '_blank';
        }
    });
}());
