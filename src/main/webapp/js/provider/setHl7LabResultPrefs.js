/*
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setHl7LabResultPrefs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let hideTimer = null;

    carlosPage.on('change', {
        'provider.hl7PrefToggle': async (checkbox) => {
            const container = checkbox.closest('[data-save-error]');
            const saveError = container ? container.dataset.saveError : '';
            const statusOutput = document.getElementById('hl7LabResultPrefsStatus');
            const successMessage = document.getElementById('successMessage');
            const requested = checkbox.checked;

            checkbox.disabled = true;
            if (statusOutput) {
                statusOutput.textContent = '';
            }
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
            try {
                const response = await carlosPage.send(checkbox.dataset.address, {value: String(requested)});
                const result = await response.json();
                if (typeof result.status !== 'boolean') {
                    throw new Error('Invalid preference response');
                }
                checkbox.checked = result.status;
                if (successMessage) {
                    successMessage.classList.remove('d-none');
                    if (hideTimer !== null) {
                        clearTimeout(hideTimer);
                    }
                    hideTimer = setTimeout(() => {
                        successMessage.classList.add('d-none');
                        hideTimer = null;
                    }, 3000);
                }
            } catch {
                checkbox.checked = !requested;
                if (statusOutput) {
                    statusOutput.textContent = saveError;
                }
            } finally {
                if (typeof window.HideSpin === 'function') {
                    window.HideSpin();
                }
                checkbox.disabled = false;
            }
        }
    });
}());
