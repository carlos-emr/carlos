/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function selectedFields() {
        return document.querySelectorAll('input[name="nameSelected"]:checked').length;
    }

    window.carlosPage.on('click', {
        'report.formOrder.select': function (box) {
            const form = box.closest('form');
            const moreMessage = form ? (form.dataset.alertMore || '') : '';
            const index = Number(box.dataset.rowIndex || '0');
            if (box.checked && selectedFields() > 1) {
                if (moreMessage) {
                    window.alert(moreMessage);
                }
                box.checked = false;
            }
            const row = box.closest('tr');
            if (row) {
                row.className = box.checked ? 'trSelected' : index % 2 === 0 ? 'trOdd' : 'trEven';
            }
        }
    });

    window.carlosPage.on('submit', {
        'report.formOrder.checkSelection': function (form, event) {
            if (selectedFields() !== 1) {
                event.preventDefault();
                const oneMessage = form.dataset.alertOne || '';
                if (oneMessage) {
                    window.alert(oneMessage);
                }
            }
        }
    });
}());
