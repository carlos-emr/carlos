/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/professionalSpecialistSearch.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { form: '', elementName: '', elementId: '' };

    carlosPage.start('specialist-search', (root) => {
        settings = JSON.parse(root.dataset.settings);
        window.focus();
    });

    function selectResult(data1, data2) {
        const opener = carlosPage.opener();
        if (!opener) {
            return;
        }
        const form = opener.document[settings.form];
        if (!form || !form.elements) {
            return;
        }
        form.elements[settings.elementId].value = data1;
        form.elements[settings.elementName].value = data2;
        window.self.close();
    }

    carlosPage.on('click', {
        'specialist-search.select': (row) => {
            selectResult(row.dataset.contactId, row.dataset.contactName);
        }
    });

    carlosPage.on('keydown', {
        'specialist-search.key': (row, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                selectResult(row.dataset.contactId, row.dataset.contactName);
            }
        }
    });
}());
