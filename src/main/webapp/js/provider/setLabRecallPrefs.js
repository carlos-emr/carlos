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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setLabRecallPrefs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function delegateCheck(form) {
        if (!form || !form.elements) {
            return;
        }
        const applyButton = form.elements['btnApply'];
        const delegateSelect = form.elements['labRecallDelegate.value'];
        if (applyButton && delegateSelect) {
            applyButton.disabled = delegateSelect.value === '';
        }
    }

    carlosPage.start('provider.labRecallPrefs', (form) => {
        delegateCheck(form);
    });

    carlosPage.on('change', {
        'provider.labRecallDelegateChanged': (select) => {
            delegateCheck(select.form);
        }
    });

    carlosPage.on('click', {
        'provider.confirmDeleteLabRecall': (button, event) => {
            if (!window.confirm(button.dataset.confirm || '')) {
                event.preventDefault();
            }
        },
        'provider.dismissLabRecallAlert': (button) => {
            const alertBanner = button.closest('.alert');
            if (alertBanner) {
                alertBanner.style.display = 'none';
            }
        }
    });
}());
