/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONUpload.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function csrfTokenValue() {
        const tokenInput = document.querySelector("input[name='CSRF-TOKEN']");
        return tokenInput ? tokenInput.value : '';
    }

    function attachCsrfToken(form) {
        const token = csrfTokenValue();
        if (!form || token.length === 0) {
            return;
        }
        let existing = form.querySelector("input[name='CSRF-TOKEN']");
        if (!existing) {
            existing = document.createElement('input');
            existing.type = 'hidden';
            existing.name = 'CSRF-TOKEN';
            form.appendChild(existing);
        }
        existing.value = token;
    }

    window.carlosPage.on('submit', {
        'billing.upload.submit': function (form, event) {
            const rawPath = form.elements.file1 ? form.elements.file1.value : '';
            const lastSep = Math.max(rawPath.lastIndexOf('\\'), rawPath.lastIndexOf('/'));
            const fileName = rawPath.substring(lastSep + 1);
            if (fileName.length > 30) {
                event.preventDefault();
                window.alert('File name: ' + fileName + ' is too long. Please rename file and upload again!');
                return;
            }
            const firstChar = fileName.substring(0, 1);
            form.action = (firstChar === 'P' || firstChar === 'S')
                ? form.dataset.raAction
                : form.dataset.errorAction;
            attachCsrfToken(form);
        }
    });
}());
