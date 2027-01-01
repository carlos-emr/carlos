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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONHistory.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        confirmUnbill: '',
        unbillAddress: '',
        demographicNo: ''
    };

    // Called by src/main/webapp/close.html via opener.popUpClosed.
    window.popUpClosed = function popUpClosed() {
        window.location.reload();
    };

    window.carlosPage.start('billing.history', function (root) {
        config = {
            confirmUnbill: root.dataset.confirmUnbill || '',
            unbillAddress: root.dataset.unbillAddress || '',
            demographicNo: root.dataset.demographicNo || ''
        };
        const table = root.querySelector('#billingHistoryTable');
        if (table && typeof window.jQuery === 'function') {
            window.jQuery(table).DataTable({
                language: {
                    url: root.dataset.dtLanguageUrl || ''
                }
            });
        }
    });

    window.carlosPage.on('click', {
        'billing.history.unbill': function (button) {
            if (!window.confirm(config.confirmUnbill)) {
                return;
            }
            const billingNo = button.dataset.billingNo || '';
            const popup = window.open(
                '',
                'unbill_popup',
                'height=700,width=720,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes'
            );
            window.carlosPostForm(
                config.unbillAddress,
                {
                    billing_no: billingNo,
                    demographic_no: config.demographicNo,
                    dboperation: 'delete_bill',
                    hotclick: '0'
                },
                { target: 'unbill_popup', popup: popup }
            );
        }
    });
}());
