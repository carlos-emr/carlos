/**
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
 * Modifications by CARLOS Contributors, 2026: derived from endYearStatement.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let contextPath = '';

    function navigateTo(varpage) {
        const page = String(varpage).trim();
        // Security: block dangerous URI schemes to prevent XSS via window.location assignment.
        if (/^(?:javascript|data|vbscript)\s*:/i.test(page)) {
            console.error('popupPage: blocked dangerous protocol');
            return;
        }
        window.location = page;
    }

    function demographicSearch() {
        const searchParam = document.getElementById('nameForlooksOnly').value;
        let url = contextPath + '/demographic/ViewDemographicSearch2ReportResults';
        url += '?originalpage=' + encodeURIComponent(contextPath + '/billing/CA/ON/endYearStatement/demosearch');
        url += '&search_mode=search_name';
        url += '&orderby=last_name, first_name';
        url += '&limit1=0&limit2=5';
        url += '&keyword=' + encodeURIComponent(searchParam);
        navigateTo(url);
    }

    function validateFields() {
        if (document.getElementById('nameForlooksOnly').value === '') {
            alert('Please select a valid patient for this report.');
            return false;
        }
        return true;
    }

    carlosPage.on('click', {
        'billing.endYearStatement.searchPatient': function () {
            demographicSearch();
        },
        'billing.endYearStatement.validate': function (_control, event) {
            if (!validateFields()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.start('billing.endYearStatement', function (config) {
        contextPath = config.dataset.contextPath || '';
        flatpickr("#fromDateParam", {dateFormat: "Y-m-d", allowInput: true});
        flatpickr("#toDateParam", {dateFormat: "Y-m-d", allowInput: true});
    });
}());
