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

    window.carlosPage.on('click', {
        'report.qbe.confirmDelete': function (button, event) {
            if (!window.confirm(button.dataset.confirmMessage || '')) {
                event.preventDefault();
            }
        },
        'report.qbe.closeAndRefresh': function () {
            const from = window.carlosPage.opener();
            if (from) {
                from.location.reload();
            }
            window.close();
        },
        'report.qbe.dismissAlert': function (button) {
            const alert = button.closest('.alert');
            if (alert) {
                alert.style.display = 'none';
            }
        }
    });
}());
