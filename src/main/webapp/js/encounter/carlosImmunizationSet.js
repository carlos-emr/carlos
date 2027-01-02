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
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/immunization/config JSP pages.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('encounter.immunization.set.focusWindow', () => {
        window.focus();
    });

    carlosPage.start('encounter.immunization.set.display', (root) => {
        const refusedLabel = root.dataset.refusedLabel || 'Refused';
        window.focus();
        window.returnEdit = function (nodeName, givenDate, refusedDate, lot, provider, comments) {
            const frm = document.forms[0];
            let label = '';
            if (givenDate) {
                label = givenDate;
            } else if (refusedDate) {
                label = refusedLabel;
            }
            const labelEl = document.getElementById(nodeName + '_label');
            if (labelEl) {
                labelEl.textContent = label;
            }
            const setField = function (suffix, val) {
                const el = (frm && frm.elements && frm.elements[nodeName + suffix])
                    || document.getElementById(nodeName + suffix);
                if (el) el.value = val;
            };
            setField('_givenDate', givenDate);
            setField('_refusedDate', refusedDate);
            setField('_lot', lot);
            setField('_provider', provider);
            setField('_comments', comments);
        };
    });

    carlosPage.on('click', {
        'encounter.immunization.set.navigate': (btn) => {
            const target = btn.dataset.targetUrl;
            if (!target) return;
            const resolved = new URL(target, window.location.href);
            if (resolved.origin !== window.location.origin
                    || (resolved.protocol !== 'http:' && resolved.protocol !== 'https:')) {
                return;
            }
            self.location.href = resolved.href;
        },
        'encounter.immunization.set.back': (_el, event) => {
            event.preventDefault();
            window.history.back();
        },
        'encounter.immunization.set.close': (_el, event) => {
            event.preventDefault();
            window.close();
        },
        'encounter.immunization.set.editDose': (btn, event) => {
            event.preventDefault();
            const root = document.querySelector('[data-start="encounter.immunization.set.display"]');
            if (!root) return;
            const nodeName = btn.dataset.nodeName || '';
            const baseUrl = root.dataset.editBaseUrl || '';
            window.open(baseUrl + '?node=' + encodeURIComponent(nodeName));
        }
    });

    carlosPage.on('change', {
        'encounter.immunization.set.switchColor': (checkbox) => {
            const td = checkbox.parentNode;
            if (td && td.classList) {
                td.classList.toggle('imm-cell-selected', checkbox.checked);
            }
        }
    });
}());
