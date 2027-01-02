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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/manageBillingPaymentType.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = null;
    let pending = false;

    carlosPage.start('billing.paymentType', function (table) {
        config = table.dataset;
        if (window.jQuery && typeof window.jQuery(table).DataTable === 'function') {
            const options = { order: [] };
            if (config.dtLanguageUrl) {
                options.language = { url: config.dtLanguageUrl };
            }
            window.jQuery(table).DataTable(options);
        }
    });

    carlosPage.on('click', {
        'billing.paymentType.remove': async function (link, event) {
            event.preventDefault();
            if (pending || !config) {
                return;
            }
            pending = true;
            try {
                const response = await carlosPage.send(config.deleteUrl, {
                    paymentTypeId: link.getAttribute('data-paymentTypeId')
                });
                const data = await response.json();
                if (data == null) {
                    window.alert(config.msgResponseError || 'Error happened after getting response!');
                    return;
                }
                if (data.ret === '0' || data.ret === 0) {
                    window.alert(config.msgDeleteSuccess || 'Successed deleting the payment type!');
                    window.location.href = config.listUrl;
                } else {
                    window.alert((config.msgDeleteFailed || 'Failed to delete the payment type, reason:') + (data.reason || ''));
                }
            } catch (error) {
                window.alert(error && error.message ? String(error.message) : (config.msgUnknownError || 'Unknown error happened!'));
            } finally {
                pending = false;
            }
        }
    });
}());
