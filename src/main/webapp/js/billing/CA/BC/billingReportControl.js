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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingReportControl.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    window.refresh = function refresh() {
        window.history.go(0);
    };

    carlosPage.on('click', {
        'billing.bc.report.unbillFlu': function (link, event) {
            event.preventDefault();
            const popup = window.open(
                '',
                'unbill_popup',
                'height=700,width=720,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0'
            );
            window.carlosPostForm(
                link.dataset.action,
                {
                    billing_no: link.dataset.billingNo || '',
                    billCode: link.dataset.billCode || '',
                    hotclick: '0'
                },
                {target: 'unbill_popup', popup: popup}
            );
        }
    });
}());
