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

    function syncProgramMeta(sel) {
        const opt = sel && sel.options[sel.selectedIndex];
        const ticklerWrap = document.getElementById('ticklerToggleWrapper');
        const ticklerCb = document.getElementById('refCreateTickler');
        const capWarn = document.getElementById('capacityWarning');
        const capConfirmWrap = document.getElementById('capacityConfirmWrapper');
        if (!capWarn || !capConfirmWrap) {
            return;
        }
        if (!opt || !opt.value) {
            capWarn.classList.add('d-none');
            capConfirmWrap.classList.add('d-none');
            return;
        }
        const isConfidential = opt.getAttribute('data-confidential') === 'true';
        if (ticklerWrap && ticklerCb) {
            if (isConfidential) {
                ticklerCb.checked = false;
                ticklerWrap.classList.add('d-none');
            } else {
                ticklerWrap.classList.remove('d-none');
            }
        }
        const atCapacity = opt.getAttribute('data-at-capacity') === 'true';
        const cap = Number.parseInt(opt.getAttribute('data-capacity') || '', 10);
        const enrolledAttr = opt.getAttribute('data-enrolled');
        const enrolled = enrolledAttr !== null && enrolledAttr !== '' ? Number.parseInt(enrolledAttr, 10) : Number.NaN;
        if (atCapacity) {
            if (!Number.isNaN(cap) && cap > 0 && !Number.isNaN(enrolled)) {
                capWarn.textContent = 'Enrolled: ' + enrolled + ' / ' + cap + ' (At Capacity)';
            } else {
                capWarn.textContent = 'This program is currently at or above capacity.';
            }
            capWarn.classList.remove('d-none');
            capConfirmWrap.classList.remove('d-none');
        } else {
            capWarn.classList.add('d-none');
            capConfirmWrap.classList.add('d-none');
        }
    }

    carlosPage.start('programs.referralForm', (root) => {
        syncProgramMeta(document.getElementById('refProgramId'));
        if (root.dataset.referralSaved === 'true') {
            try {
                const bc = new BroadcastChannel('carlos-clinical-programs');
                const demographicNo = Number.parseInt(root.dataset.demographicNo || '0', 10);
                bc.postMessage({
                    type: 'referral-updated',
                    demographicNo: Number.isNaN(demographicNo) ? 0 : demographicNo
                });
                bc.close();
            } catch {
                // BroadcastChannel optional
            }
        }
    });

    carlosPage.on('change', {
        'programs.referralProgram': (select) => syncProgramMeta(select)
    });
}());
