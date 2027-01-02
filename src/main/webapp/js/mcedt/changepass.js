/*
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/changepass.jsp.
 */
(function () {
    'use strict';

    function rootOf(control) {
        return control?.closest('[data-start="mcedt.changepass"]')
            ?? document.querySelector('[data-start="mcedt.changepass"]');
    }

    carlosPage.start('mcedt.changepass', (part) => {
        if (part.dataset.passwordChanged !== 'true') {
            return;
        }
        function notifyAndReturn() {
            window.alert(part.dataset.passwordChangedMessage);
            window.location.href = part.dataset.homeAddress;
        }
        if (document.readyState === 'complete') {
            notifyAndReturn();
        } else {
            window.addEventListener('load', notifyAndReturn, {once: true});
        }
    });

    carlosPage.on('submit', {
        'mcedt.changepass.validate': (form, event) => {
            const root = rootOf(form);
            const password = document.getElementById('password')?.value ?? '';
            if (password === '') {
                window.alert(root ? root.dataset.passwordRequired : '');
                event.preventDefault();
                return;
            }
            if (password !== (document.getElementById('conPassword')?.value ?? '')) {
                window.alert(root ? root.dataset.passwordMismatch : '');
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'mcedt.changepass.cancel': (button) => {
            window.location.href = button.dataset.href;
        }
    });
}());
