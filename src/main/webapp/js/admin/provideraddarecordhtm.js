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
 * Modifications by CARLOS Contributors, 2026: extracted from admin/provideraddarecordhtm.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('admin.providerAdd', (root) => {
        const providerNo = root.querySelector('input[name="provider_no"]');
        if (providerNo) {
            providerNo.focus();
            providerNo.select();
        }
    });

    carlosPage.on('click', {
        'admin.providerAdd.suggestNo': (button) => {
            const form = button.form || document.forms.namedItem('searchprovider');
            if (form && form.elements.provider_no) {
                form.elements.provider_no.value = button.dataset.suggestedNo || '';
            }
        }
    });

    carlosPage.on('blur', {
        'admin.providerAdd.uppercase': (input) => {
            input.value = input.value.toUpperCase();
        }
    });

    carlosPage.on('change', {
        'admin.providerAdd.typeChanged': (select) => {
            const $ = window.jQuery;
            if (select.value === 'resident') {
                $('.supervisor').slideDown(600);
                $('#supervisor').focus();
            } else if ($('.supervisor').is(':visible')) {
                $('.supervisor').slideUp(600);
            }
        }
    });

    carlosPage.on('submit', {
        'admin.providerAdd.validate': (form, event) => {
            const providerNo = form.elements.provider_no ? form.elements.provider_no.value : '';
            const lastName = form.elements.last_name ? form.elements.last_name.value : '';
            const firstName = form.elements.first_name ? form.elements.first_name.value : '';
            const providerType = form.elements.provider_type ? form.elements.provider_type.value : '';

            if (providerNo === '' || lastName === '' || firstName === '' || providerType === '') {
                window.alert(form.dataset.msgInputKeyword || 'You forgot to input a keyword!');
                event.preventDefault();
                return;
            }

            const practitionerNo = form.elements.practitionerNo ? form.elements.practitionerNo.value : '';
            const practitionerNoType = form.elements.practitionerNoType;
            if (practitionerNo !== '' && practitionerNoType) {
                const selected = practitionerNoType.options[practitionerNoType.selectedIndex];
                if (!selected || selected.value === '') {
                    window.alert(form.dataset.msgCollegeType || 'Please choose a college type.');
                    event.preventDefault();
                    return;
                }
            }

            if (!(providerNo === '-new-' || /^[1-9]\d*$/.test(providerNo))) {
                window.alert(form.dataset.msgProviderNoNumber || 'Provider No. must be a number.');
                event.preventDefault();
            }
        }
    });
}());
