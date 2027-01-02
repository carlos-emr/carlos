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

    function updateSetBox() {
        const demographicCheckbox = document.getElementById('select_demographic_no');
        const setBox = document.getElementById('submitPatientSet');
        if (demographicCheckbox && setBox) {
            setBox.style.display = demographicCheckbox.checked ? '' : 'none';
        }
    }

    window.carlosPage.start('report.demographicReport', function () {
        updateSetBox();
        if (window.Calendar && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: 'asofDate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'date',
                singleClick: true,
                step: 1
            });
        }
    });

    window.carlosPage.on('change', {
        'report.demographicReport.toggleSetBox': updateSetBox
    });

    window.carlosPage.on('click', {
        'report.demographicReport.back': function (button) {
            try {
                if (window.history.length > 1) {
                    window.history.back();
                } else {
                    const opener = window.carlosPage.opener();
                    if (opener) {
                        opener.location.reload();
                        window.close();
                    } else if (button.dataset.reportIndexUrl) {
                        window.location.href = button.dataset.reportIndexUrl;
                    }
                }
            } catch {
                window.history.back();
            }
        }
    });

    window.carlosPage.on('submit', {
        'report.demographicReport.validate': function (form, event) {
            const checkboxes = form.querySelectorAll('input[name="select"]');
            let hasSelection = false;
            for (const checkbox of checkboxes) {
                if (checkbox.checked) {
                    hasSelection = true;
                    break;
                }
            }
            if (!hasSelection) {
                window.alert('Please select at least one field');
                event.preventDefault();
            }
        }
    });
}());
