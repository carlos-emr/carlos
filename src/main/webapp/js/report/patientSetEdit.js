/*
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    window.carlosPage.start('report.patientSetEdit', function (root) {
        if (window.bootstrap && typeof window.bootstrap.Tooltip === 'function') {
            root.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
                new window.bootstrap.Tooltip(el);
            });
        }

        const table = root.querySelector('#demoTable');
        if (table && window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.DataTable === 'function') {
            window.jQuery(table).DataTable({
                columnDefs: [
                    {
                        searchable: false,
                        orderable: false,
                        targets: 0
                    }
                ],
                order: [[1, 'asc']],
                paging: false,
                language: {
                    url: root.dataset.dtLanguageUrl || ''
                }
            });
        }
    });

    window.carlosPage.on('change', {
        'report.patientSetEdit.selectAll': function (control) {
            document.querySelectorAll('#demoTable input[name="demoNo"]').forEach(function (box) {
                box.checked = control.checked;
            });
        }
    });
}());
