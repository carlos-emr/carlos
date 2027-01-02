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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/providerupdateprovider.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {
        inputKeyword: '',
        chooseCollegeType: ''
    };

    function focusLastName(form) {
        const lastName = form.elements.namedItem('last_name');
        if (lastName && typeof lastName.focus === 'function') {
            lastName.focus();
            if (typeof lastName.select === 'function') {
                lastName.select();
            }
        }
    }

    function toggleSupervisor(selectEl) {
        if (!window.jQuery) {
            return;
        }
        const $ = window.jQuery;
        if ($(selectEl).val() === 'resident') {
            $('.supervisor').slideDown(600);
            $('#supervisor').focus();
        } else if ($('.supervisor').is(':visible')) {
            $('.supervisor').slideUp(600);
            $('#supervisor').val('');
        }
    }

    function validateForm(form) {
        const providerNo = form.elements.namedItem('provider_no');
        const lastName = form.elements.namedItem('last_name');
        const firstName = form.elements.namedItem('first_name');
        const providerType = form.elements.namedItem('provider_type');

        if (!providerNo.value || !lastName.value || !firstName.value || !providerType.value) {
            window.alert(settings.inputKeyword);
            return false;
        }

        const practitionerNo = form.elements.namedItem('practitionerNo');
        const practitionerNoType = form.elements.namedItem('practitionerNoType');
        if (practitionerNo && practitionerNo.value !== '' && practitionerNoType) {
            const selected = practitionerNoType.options[practitionerNoType.selectedIndex];
            if (!selected || selected.value === '') {
                window.alert(settings.chooseCollegeType);
                return false;
            }
        }
        return true;
    }

    carlosPage.start('admin.providerUpdateForm', (form) => {
        if (form.dataset.settings) {
            settings = JSON.parse(form.dataset.settings);
        }
        focusLastName(form);
    });

    carlosPage.on('change', {
        'admin.providerUpdateForm.providerType': (selectEl) => {
            toggleSupervisor(selectEl);
        }
    });

    carlosPage.on('submit', {
        'admin.providerUpdateForm.submit': (form, event) => {
            if (!validateForm(form)) {
                event.preventDefault();
            }
        }
    });
}());
