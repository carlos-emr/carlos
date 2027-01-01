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
 * Modifications by CARLOS Contributors, 2026: extracted from admin/providerRole.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let items = [];

    carlosPage.start('admin.providerRole', (root) => {
        items = Array.from(root.querySelectorAll('[data-primary-role-item]')).map((node) => ({
            providerNo: node.dataset.providerNo || '',
            roleId: node.dataset.roleId || '',
            roleName: node.dataset.roleName || ''
        }));

        const provider = document.getElementById('primaryRoleProvider');
        if (provider) {
            provider.value = '';
        }

        window.focus();
        if (document.forms[0] && document.forms[0].elements.keyword) {
            document.forms[0].elements.keyword.select();
        }
        const scrollY = Number.parseInt(root.dataset.scrollPosition || '', 10);
        if (Number.isFinite(scrollY)) {
            window.scrollTo(0, scrollY);
        }
    });

    carlosPage.on('submit', {
        'admin.providerRole.recordScroll': (form) => {
            if (form && form.elements.scrollPosition) {
                form.elements.scrollPosition.value = window.scrollY;
            }
        }
    });

    carlosPage.on('change', {
        'admin.providerRole.toggleAddButton': (select) => {
            const form = select.form;
            if (!form) {
                return;
            }
            const formClass = form.getAttribute('class') || '';
            const forms = formClass ? document.getElementsByClassName(formClass) : [form];
            const selectedRoleValues = [];
            for (let i = 0; i < forms.length; i++) {
                if (forms[i].elements.roleNew) {
                    selectedRoleValues.push(forms[i].elements.roleNew.dataset.org);
                }
            }
            const addButton = Array.from(form.elements).find((button) => button.classList.contains('add-role'));
            if (addButton) {
                addButton.disabled = selectedRoleValues.includes(select.value);
            }
        },
        'admin.providerRole.chooseProvider': () => {
            const roleSelect = window.jQuery('#primaryRoleRole');
            roleSelect.find('option').remove();
            const providerSelect = document.getElementById('primaryRoleProvider');
            if (!providerSelect) {
                return;
            }
            const provider = providerSelect.value;
            for (let i = 0; i < items.length; i++) {
                if (items[i].providerNo === provider && items[i].roleId !== '') {
                    // Built with DOM APIs so a role name stays text, whatever characters it holds.
                    roleSelect.append(window.jQuery('<option>').val(items[i].roleName).text(items[i].roleName));
                }
            }
        }
    });

    carlosPage.on('click', {
        'admin.providerRole.validatePrimary': (_control, event) => {
            const providerEl = document.getElementById('primaryRoleProvider');
            const roleEl = document.getElementById('primaryRoleRole');
            const providerNo = providerEl ? providerEl.value : '';
            const roleName = roleEl ? roleEl.value : '';
            if (providerNo === '' || roleName === '') {
                window.alert('Please enter in a provider and a corresponding role');
                event.preventDefault();
            }
        }
    });
}());
