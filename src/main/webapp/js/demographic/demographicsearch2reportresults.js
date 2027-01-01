/*
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicsearch2reportresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        originalPage: '',
        caisi: false,
        formName: '',
        elementName: '',
        elementId: ''
    };

    function addName(demographicNo, lastname, firstname, chartno) {
        const form = document.forms.namedItem('addform');
        if (!form) {
            return false;
        }
        form.action = config.originalPage;
        form.elements.namedItem('demographic_no').value = demographicNo;
        form.elements.namedItem('chart_no').value = decodeURIComponent(chartno);
        form.elements.namedItem('demographicNoParam').value = demographicNo;
        form.elements.namedItem('firstNameParam').value = decodeURIComponent(firstname);
        form.elements.namedItem('lastNameParam').value = decodeURIComponent(lastname);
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
        if (config.caisi) {
            addNameCaisi(demographicNo, lastName, firstName);
        } else {
            addName(demographicNo, lastName, firstName, chartNo);
        }
    }

    window.carlosPage.start('demographic.report-picker', function (container) {
        config = {
            originalPage: container.dataset.originalPage || '',
            caisi: container.dataset.caisi === 'true',
            formName: container.dataset.formName || '',
            elementName: container.dataset.elementName || '',
            elementId: container.dataset.elementId || ''
        };
    });

    window.carlosPage.on('click', {
        'report-picker.select-row': function (control, event) {
            if (event.target && event.target.closest('[data-on-click="report-picker.select-button"]')) {
                return;
            }
            pickPatient(control);
        },
        'report-picker.select-button': function (control, event) {
            event.stopPropagation();
            pickPatient(control);
        },
        'report-picker.back': function (control, event) {
            event.preventDefault();
            history.go(-1);
        }
    });
})();
