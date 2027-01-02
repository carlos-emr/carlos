/**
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/onGenRASummary.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const SUM_COLS = [7, 8, 9, 10, 11];
    const SUM_IDS = ['amountSubmit', 'amountPay', 'clinicPay', 'hospitalPay', 'OBPay'];

    function updateSums(api) {
        SUM_COLS.forEach(function (colIdx, i) {
            const total = api.column(colIdx, { search: 'applied' }).data().reduce(function (a, b) {
                return a + (parseFloat(String(b).replace(/[^\d.-]/g, '')) || 0);
            }, 0);
            const cell = document.getElementById(SUM_IDS[i]);
            if (cell) {
                cell.textContent = total.toFixed(2);
            }
        });
    }

    carlosPage.start('billing.raSummary', function (tableElement) {
        const loadingMsg = document.getElementById('loadingMsg');
        if (loadingMsg) {
            loadingMsg.style.display = 'none';
        }
        const $ = window.jQuery;
        if (!$) {
            return;
        }
        const multisites = tableElement.dataset.multisites === 'true';
        const table = $(tableElement).DataTable({
            paging: false,
            info: false,
            searching: multisites,
            ordering: true,
            autoWidth: false,
            columnDefs: [{ targets: 13, visible: false }],
            initComplete: function () {
                if (!multisites) {
                    return;
                }
                const api = this.api();
                const siteCol = api.column(13);
                const $select = $('<select class="positionFilter"></select>');
                $select.append($('<option>').val('').text(' [ Show all clinics ] '));
                siteCol.data().unique().sort().each(function (d) {
                    if (d && d.trim()) {
                        $select.append($('<option>').val(d.trim()).text(d.trim()));
                    }
                });
                $select.on('change', function () {
                    siteCol.search(
                        $(this).val() ? '^' + $.fn.dataTable.util.escapeRegex($(this).val()) + '$' : '',
                        true,
                        false
                    ).draw();
                });
                $(api.table().container()).before($select);
            },
            drawCallback: function () {
                updateSums(this.api());
            }
        });
        updateSums(table);
    });
}());
