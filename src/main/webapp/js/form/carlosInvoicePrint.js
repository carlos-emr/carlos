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
 * PDF print handler for formInvoice.jsp, kept separate from carlosClinicalPartA.js
 * so createpdf stays scoped to the Invoice form in WAF exclusions.
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'clinical.print-invoice': (button, event) => {
            const form = button.closest('form') || document.forms[0];
            if (!form) {
                return;
            }
            if (!window.carlosClinicalPartA || !window.carlosClinicalPartA.validateForm(form)) {
                event.preventDefault();
                return;
            }
            form.action = "form/createpdf?__title=Invoice&__cfgfile=invoice&__template=invoice";
            form.target = '_blank';
        }
    });
}());
