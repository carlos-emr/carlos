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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/admin/adminnewgroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('admin.newGroup', () => {
        window.focus();
        // The deletion notice renders the same form without the group name field.
        var groupName = document.UPDATEPRE && document.UPDATEPRE.mygroup_no;
        if (groupName) {
            groupName.focus();
            groupName.select();
        }
        if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
            parent.parent.resizeIframe(document.documentElement.scrollHeight);
        }
    });

    carlosPage.on('submit', {
        'admin.newGroup.validate': (form, event) => {
            const groupInput = form.elements.mygroup_no;
            const group = groupInput ? groupInput.value : '';
            if (group.length <= 0 || group <= ' ') {
                event.preventDefault();
                window.alert(form.dataset.groupRequiredMsg || '');
                return;
            }
            const checkboxes = form.querySelectorAll('input[name="data"]');
            let checked = false;
            for (const checkbox of checkboxes) {
                if (checkbox.checked) {
                    checked = true;
                    break;
                }
            }
            if (!checked) {
                event.preventDefault();
                window.alert(form.dataset.chooseProvidersMsg || '');
            }
        }
    });
}());
