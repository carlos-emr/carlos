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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        dobFormatMessage: '',
        originalPage: '',
        caisi: false,
        formName: '',
        elementName: '',
        elementId: ''
    };

    function showHideItem(id) {
        const element = document.getElementById(id);
        if (!element) {
            return;
        }
        element.style.display = element.style.display === 'inline' ? 'none' : 'inline';
    }

    function checkTypeIn() {
        const form = document.titlesearch;
        if (!form) {
            return true;
        }
        const keyword = form.keyword;
        if (/^%b610054[0-9]{10}/.test(keyword.value)) {
            keyword.value = keyword.value.substring(8, 18);
            form.search_mode.value = 'search_hin';
            return true;
        }
        if (form.search_mode.value === 'search_dob') {
            let value = keyword.value.trim();
            if (/^[0-9]{8}$/.test(value)) {
                keyword.value = window.CarlosDobSearch.format(value);
                value = keyword.value;
            }
            if (value.length > 0 && !window.CarlosDobSearch.isValid(value)) {
                alert(config.dobFormatMessage);
                return false;
            }
        }
        return true;
    }

    function addName(demographicNo, lastname, firstname, chartno, messageId, doctorNo) {
        const form = document.forms.namedItem('addform');
        if (!form) {
            return false;
        }
        form.action = config.originalPage;
        form.elements.namedItem('demographic_no').value = demographicNo;
        form.elements.namedItem('chart_no').value = decodeURIComponent(chartno);
        form.elements.namedItem('name').value = decodeURIComponent(lastname) + ',' + decodeURIComponent(firstname);
        form.elements.namedItem('bFirstDisp').value = 'false';
        form.elements.namedItem('messageID').value = messageId;
        form.elements.namedItem('doctor_no').value = doctorNo;
        form.submit();
        return true;
    }

    function addNameCaisi(demographicNo, lastname, firstname) {
        const fullname = decodeURIComponent(lastname) + ',' + decodeURIComponent(firstname);
        const openerWindow = window.carlosPage.opener();
        if (openerWindow && openerWindow.document && openerWindow.document[config.formName] != null) {
            const targetForm = openerWindow.document[config.formName];
            if (targetForm.elements[config.elementName] != null) {
                targetForm.elements[config.elementName].value = fullname;
            }
            if (targetForm.elements[config.elementId] != null) {
                targetForm.elements[config.elementId].value = demographicNo;
            }
        }
        self.close();
    }

    function pickPatient(control) {
        const row = control.closest('[data-demographic-no]') || control;
        const demographicNo = row.dataset.demographicNo || '';
        const lastName = row.dataset.lastName || '';
        const firstName = row.dataset.firstName || '';
        const chartNo = row.dataset.chartNo || '';
        const messageId = row.dataset.messageId || '';
        const doctorNo = row.dataset.doctorNo || '';
        if (config.caisi) {
            addNameCaisi(demographicNo, lastName, firstName);
        } else {
            addName(demographicNo, lastName, firstName, chartNo, messageId, doctorNo);
        }
    }

    window.carlosPage.start('demographic.appt-picker', function (container) {
        config = {
            dobFormatMessage: container.dataset.dobFormatMessage || '',
            originalPage: container.dataset.originalPage || '',
            caisi: container.dataset.caisi === 'true',
            formName: container.dataset.formName || '',
            elementName: container.dataset.elementName || '',
            elementId: container.dataset.elementId || ''
        };
        const form = document.titlesearch;
        if (form && form.keyword) {
            window.focus();
            form.keyword.focus();
            form.keyword.select();
        }
    });

    window.carlosPage.on('submit', {
        'picker.search-submit': function (form, event) {
            if (!checkTypeIn()) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('change', {
        'picker.search-mode': function (select) {
            if (select.value === 'search_dob' && document.titlesearch) {
                document.titlesearch.keyword.value = '';
            }
        }
    });

    window.carlosPage.on('input', {
        'picker.keyword-input': function (input) {
            if (document.titlesearch && document.titlesearch.search_mode.value === 'search_dob') {
                window.CarlosDobSearch.formatInput(input);
            }
        }
    });

    window.carlosPage.on('click', {
        'picker.toggle-search': function (control, event) {
            event.preventDefault();
            showHideItem(control.dataset.target || 'demographicSearch');
        },
        'picker.search-inactive': function () {
            if (document.titlesearch) {
                document.titlesearch.ptstatus.value = 'inactive';
                if (checkTypeIn()) {
                    document.titlesearch.submit();
                }
            }
        },
        'picker.search-all': function () {
            if (document.titlesearch) {
                document.titlesearch.ptstatus.value = '';
                if (checkTypeIn()) {
                    document.titlesearch.submit();
                }
            }
        },
        'picker.select-row': function (control, event) {
            if (event.target && event.target.closest('[data-on-click="picker.select-button"]')) {
                return;
            }
            pickPatient(control);
        },
        'picker.select-button': function (control, event) {
            event.stopPropagation();
            pickPatient(control);
        }
    });
})();
