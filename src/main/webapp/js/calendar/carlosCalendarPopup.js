/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from calendar/oscarCalendarPopup.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let popupType = '';
    let openerForm = '';
    let openerElement = '';
    let year = '';
    let month = '';

    function typeInDate(year1, month1, day1) {
        const opener = carlosPage.opener();
        window.close();
        if (opener && opener.document && opener.document.serviceform && opener.document.serviceform.xml_vdate) {
            opener.document.serviceform.xml_vdate.value = year1 + '-' + month1 + '-' + day1;
        }
    }

    function typeSrvDate(year1, month1, day1) {
        const opener = carlosPage.opener();
        window.close();
        if (opener && opener.document && opener.document.serviceform
                && opener.document.serviceform.xml_appointment_date) {
            opener.document.serviceform.xml_appointment_date.value = year1 + '-' + month1 + '-' + day1;
        }
    }

    // Writes the picked day into the opener's field: the named form's element, or else the first field with that name.
    function typeCaisiDate(formName, elementName, year1, month1, day1) {
        const opener = carlosPage.opener();
        const doc = opener && !opener.closed ? opener.document : null;
        const form = doc ? doc.forms.namedItem(formName) : null;
        let field = form ? form.elements.namedItem(elementName) : null;
        if (!field && doc) {
            field = doc.getElementsByName(elementName)[0] || null;
        }
        if (field) {
            field.value = year1 + '-' + month1 + '-' + day1;
        }
        window.close();
    }

    carlosPage.start('calendar.popup', (root) => {
        popupType = root.dataset.type || '';
        openerForm = root.dataset.openerForm || '';
        openerElement = root.dataset.openerElement || '';
        year = root.dataset.year || '';
        month = root.dataset.month || '';
        window.focus();
    });

    carlosPage.on('click', {
        'calendar.popup.pick': (link, event) => {
            event.preventDefault();
            const day = link.dataset.day || '';
            if (popupType === 'admission') {
                typeInDate(year, month, day);
            } else if (popupType === 'caisi') {
                typeCaisiDate(openerForm, openerElement, year, month, day);
            } else {
                typeSrvDate(year, month, day);
            }
        }
    });
}());
