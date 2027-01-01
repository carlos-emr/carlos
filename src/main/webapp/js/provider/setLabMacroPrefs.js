/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setLabMacroPrefs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function assembleJSON(form) {
        // When the raw JSON editor is visible, submit its text unchanged.
        const rawPanel = document.getElementById('raw');
        if (rawPanel && rawPanel.style.display !== 'none') {
            return true;
        }

        const macros = [];
        const elements = document.querySelectorAll('[id^="macro_"]');

        elements.forEach((el) => {
            if (window.getComputedStyle(el).display !== 'none') {
                const suffix = el.id.split('_')[1];
                const nameField = document.getElementById('name_' + suffix);

                if (nameField && nameField.value.length > 0) {
                    const commentField = document.getElementById('comment_' + suffix);
                    const ticklerTo = document.getElementById('ticklerTo_' + suffix);
                    const messageField = document.getElementById('message_' + suffix);
                    const quantityField = document.getElementById('quantity_' + suffix);
                    const timeUnitsField = document.getElementById('timeUnits_' + suffix);

                    const macroObj = {
                        name: nameField.value,
                        acknowledge: {
                            comment: commentField ? commentField.value : ''
                        },
                        closeOnSuccess: true
                    };

                    if (ticklerTo && ticklerTo.value.length > 0) {
                        macroObj.tickler = {
                            taskAssignedTo: ticklerTo.value,
                            message: messageField ? messageField.value : ''
                        };

                        if (quantityField && parseInt(quantityField.value, 10) > 0) {
                            macroObj.tickler.quantity = parseInt(quantityField.value, 10);
                            macroObj.tickler.timeUnits = timeUnitsField ? parseInt(timeUnitsField.value, 10) : 1;
                        }
                    }

                    macros.push(macroObj);
                }
            }
        });

        const jsonStr = macros.length > 0 ? JSON.stringify(macros) : '';

        if (jsonStr === '' && elements.length > 1) {
            if (!window.confirm(form.dataset.confirmDeleteAll || '')) {
                return false;
            }
        }

        const jsonOutput = document.getElementById('macroJSON');
        if (!jsonOutput) {
            window.alert(form.dataset.missingJsonField || '');
            return false;
        }

        jsonOutput.value = jsonStr;
        return true;
    }

    carlosPage.on('submit', {
        'provider.assembleLabMacros': (form, event) => {
            if (!assembleJSON(form)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'provider.deleteLabMacro': (button) => {
            const row = document.getElementById(button.dataset.rowId);
            if (row) {
                row.style.display = 'none';
            }
        },
        'provider.toggleLabMacroRaw': () => {
            const rawPanel = document.getElementById('raw');
            if (rawPanel) {
                rawPanel.style.display = (rawPanel.style.display === 'none') ? 'block' : 'none';
            }
        }
    });
}());
