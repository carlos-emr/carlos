/**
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
 * Modifications by CARLOS Contributors, 2026: extracted from admin/providerAddRole.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function hasValidRoleName(control) {
        const form = control.form || document.forms[0];
        const roleInput = form ? form.elements.role_name : document.getElementById('role_name');
        if (!roleInput || roleInput.value.length < 2) {
            const root = document.querySelector('[data-start="admin.providerAddRole"]');
            window.alert(root && root.dataset.msgTypeRole ? root.dataset.msgTypeRole : 'You must type in a role name.');
            return false;
        }
        return true;
    }

    carlosPage.start('admin.providerAddRole', (root) => {
        window.focus();
        const roleInput = document.getElementById('role_name');
        if (roleInput) {
            roleInput.focus();
            roleInput.select();
        }
        const currentRoles = JSON.parse(root.dataset.roles || '[]');
        window.jQuery('#role_name').autocomplete({
            source: currentRoles,
            minLength: 2
        });
    });

    carlosPage.on('click', {
        'admin.providerAddRole.search': (control, event) => {
            if (!hasValidRoleName(control)) {
                event.preventDefault();
            }
        },
        'admin.providerAddRole.save': (control, event) => {
            if (!hasValidRoleName(control)) {
                event.preventDefault();
                return;
            }
            const root = document.querySelector('[data-start="admin.providerAddRole"]');
            const message = root && root.dataset.msgConfirmSave ? root.dataset.msgConfirmSave : 'Save this role?';
            if (!window.confirm(message)) {
                event.preventDefault();
            }
        }
    });
}());
