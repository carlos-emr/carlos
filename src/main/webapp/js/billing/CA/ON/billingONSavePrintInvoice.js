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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONSavePrintInvoice.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSafeLocalUrl(url) {
        return typeof url === 'string'
            && url.startsWith('/')
            && !url.startsWith('//')
            && !url.includes('\\')
            && !/[\r\n]/.test(url);
    }

    function openInvoicePopup(height, width, url) {
        if (!isSafeLocalUrl(url)) {
            return;
        }
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, 'billcorrection', windowProps);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window;
            }
            popup.focus();
        }
    }

    function notifyScheduleRefresh() {
        try {
            const opener = window.carlosPage.opener();
            if (opener && typeof opener.refresh === 'function') {
                opener.refresh();
                return;
            }
        } catch (err) {
            // Fall back to BroadcastChannel when opener is closed or inaccessible.
        }
        if (typeof BroadcastChannel === 'function') {
            new BroadcastChannel('carlos_schedule_refresh').postMessage('refresh');
        }
    }

    window.carlosPage.start('billing.save.printInvoice', function (element) {
        openInvoicePopup(700, 720, element.dataset.invoiceUrl || '');
        window.close();
        notifyScheduleRefresh();
    });
}());
