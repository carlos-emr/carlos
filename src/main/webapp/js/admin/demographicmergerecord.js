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
 * Modifications by CARLOS Contributors, 2026: derived from demographicmergerecord.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let dobFormatMessage = '';
    let confirmMergeMessage = '';

    function checkTypeIn() {
        const form = document.titlesearch;
        const keyword = form.keyword;
        // Preserve Ontario card-swiping support when selecting a patient.
        if (/^%b610054[0-9]{10}/.test(keyword.value)) {
            keyword.value = keyword.value.substring(8, 18);
            form.search_mode.value = 'search_hin';
            return true;
        }
        if (form.search_mode.value === 'search_dob') {
            let value = keyword.value.trim();
            // Server-populated/restored values need not fire an input event.
            if (/^[0-9]{8}$/.test(value)) {
                keyword.value = CarlosDobSearch.format(value);
                value = keyword.value;
            }
            if (value.length > 0 && !CarlosDobSearch.isValid(value)) {
                alert(dobFormatMessage);
                return false;
            }
        }
        return true;
    }

    function confirmMerge() {
        if (!confirm(confirmMergeMessage)) {
            return false;
        }
        return checkTypeIn();
    }

    carlosPage.start('admin.demographicmergerecord', function (root) {
        dobFormatMessage = root.dataset.dobFormatMessage || '';
        confirmMergeMessage = root.dataset.confirmMergeMessage || '';
        if (root.dataset.outcomeMessage) {
            alert(root.dataset.outcomeMessage);
        }
    });

    carlosPage.on('input', {
        'admin.demographicmergerecord.formatDob': function (input) {
            if (document.titlesearch.search_mode.value === 'search_dob') {
                CarlosDobSearch.formatInput(input);
            }
        }
    });

    carlosPage.on('submit', {
        'admin.demographicmergerecord.search': function (form, event) {
            if (!checkTypeIn()) {
                event.preventDefault();
            }
        },
        'admin.demographicmergerecord.confirmMerge': function (form, event) {
            if (!confirmMerge()) {
                event.preventDefault();
            }
        }
    });
}());
