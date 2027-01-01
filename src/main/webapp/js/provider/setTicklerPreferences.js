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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setTicklerPreferences.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function updateTaskAssignee(value) {
        const field = document.getElementById('taskAssignee');
        if (field) {
            field.value = value;
        }
    }

    function checkAssignee() {
        const defaultRadio = document.getElementById('taskAssigneeDefault');
        const mrpRadio = document.getElementById('taskAssigneeMRP');
        const providerRadio = document.getElementById('taskAssigneeProvider');
        const select = document.getElementById('assigneeSelect');
        if (!defaultRadio || !mrpRadio || !providerRadio || !select) {
            return;
        }
        const defaultSelected = defaultRadio.checked;
        const mrpSelected = mrpRadio.checked;
        const providerSelected = providerRadio.checked;
        document.getElementById('taskAssigneeDefaultContainer').style.display = defaultSelected ? 'block' : 'none';
        document.getElementById('taskAssigneeMRPContainer').style.display = mrpSelected ? 'block' : 'none';
        document.getElementById('taskAssigneeProviderContainer').style.display = providerSelected ? 'block' : 'none';
        select.disabled = !providerSelected;
        updateTaskAssignee(providerSelected ? select.value : mrpSelected ? 'mrp' : '');
    }

    carlosPage.start('provider.ticklerPreferences', () => {
        checkAssignee();
    });

    carlosPage.on('change', {
        'provider.ticklerAssigneeChanged': () => {
            checkAssignee();
        },
        'provider.ticklerAssigneeSelect': (select) => {
            updateTaskAssignee(select.value);
        }
    });

    carlosPage.on('click', {
        'provider.dismissTicklerAlert': (button) => {
            const alertBanner = button.closest('.alert');
            if (alertBanner) {
                alertBanner.style.display = 'none';
            }
        }
    });
}());
