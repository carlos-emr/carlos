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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * CARLOS EMR Project - https://github.com/carlos-emr/carlos
 */
(function () {
    'use strict';

    carlosPage.start('fax.eform-missing-content', (form) => {
        const status = document.getElementById('approve-incomplete-eform-fax-status');
        if (!status) {
            return;
        }
        form.addEventListener('submit', (event) => {
            if (form.dataset.submitting === 'true') {
                event.preventDefault();
                return;
            }
            form.dataset.submitting = 'true';
            const submit = form.querySelector('button[type="submit"]');
            if (!submit) {
                return;
            }
            submit.disabled = true;
            const label = submit.querySelector('.approval-button-label');
            if (label) {
                label.textContent = submit.dataset.submittingLabel || '';
            }
            const spinner = submit.querySelector('.spinner-border');
            if (spinner) {
                spinner.classList.remove('d-none');
            }
            status.textContent = submit.dataset.submittingLabel || '';
            status.classList.remove('visually-hidden');
        });
    });
}());
