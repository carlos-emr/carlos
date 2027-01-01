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
 * Modifications by CARLOS Contributors, 2026: derived from billingOHIPsimulation.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function initSimulation() {
        // registerFormSubmit is defined on the administration/index.jsp parent
        // page where this view is normally loaded into a dynamic-content area.
        // Guard for standalone loads (direct URL) so a missing wrapper doesn't
        // throw a ReferenceError on every render.
        if (typeof registerFormSubmit === 'function') {
            registerFormSubmit('serviceform', 'dynamic-content');
        }

        if (typeof flatpickr === 'function') {
            flatpickr('#xml_vdate', {dateFormat: 'Y-m-d', allowInput: true});
            flatpickr('#xml_appointment_date', {dateFormat: 'Y-m-d', allowInput: true});
        }
    }

    if (typeof window.carlosPage === 'object' && window.carlosPage) {
        window.carlosPage.start('billing.ohipSimulation', initSimulation);
        window.carlosPage.on('click', {
            'billing.simulation.showRecords': function (button) {
                var rows = document.getElementsByClassName(button.dataset.rowClass || '');
                for (var i = 0; i < rows.length; i++) {
                    rows[i].style.display = '';
                }
                button.style.display = 'none';
                var hideButton = document.getElementById(button.dataset.hideId || '');
                if (hideButton) {
                    hideButton.style.display = '';
                }
            },
            'billing.simulation.hideRecords': function (button) {
                var rows = document.getElementsByClassName(button.dataset.rowClass || '');
                for (var i = 0; i < rows.length; i++) {
                    rows[i].style.display = 'none';
                }
                button.style.display = 'none';
                var showButton = document.getElementById(button.dataset.showId || '');
                if (showButton) {
                    showButton.style.display = '';
                }
            },
            'billing.simulation.showRemainingErrors': function (button) {
                var extra = button.nextElementSibling;
                if (extra) {
                    extra.style.display = '';
                }
                button.style.display = 'none';
            }
        });
    } else {
        initSimulation();
    }
}());
