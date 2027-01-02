/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
(function () {
    'use strict';

    window.carlosPage.start('report.phcp', function () {
        window.focus();
        if (window.Calendar && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: 'startDate',
                ifFormat: '%Y/%m/%d',
                showsTime: false,
                button: 'startDate_cal',
                singleClick: true,
                step: 1
            });
            window.Calendar.setup({
                inputField: 'endDate',
                ifFormat: '%Y/%m/%d',
                showsTime: false,
                button: 'endDate_cal',
                singleClick: true,
                step: 1
            });
        }
    });

    window.carlosPage.on('submit', {
        'report.phcp.validate': function (form, event) {
            const missingProvider = !form.providerNoDoctor.value
                && !form.providerNoResident.value
                && !form.providerNoNP.value
                && !form.providerNoSW.value;
            if (!form.codeType.value || !form.startDate.value || !form.endDate.value || missingProvider) {
                event.preventDefault();
                const message = form.dataset.alertSelectItems || '';
                if (message) {
                    window.alert(message);
                }
            }
        }
    });
}());
