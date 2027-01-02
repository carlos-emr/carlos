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
 * Modifications by CARLOS Contributors, 2026: derived from
 * WEB-INF/jsp/demographic/procontactSearch.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { form: '', elementName: '', elementId: '' };

    carlosPage.start('procontact-search', (root) => {
        settings = JSON.parse(root.dataset.settings);
        window.focus();
    });

    function selectResult(data1, data2) {
        const opener = carlosPage.opener();
        if (!opener) {
            return;
        }
        const parts = data1.split('_');
        const contactType = (parts[0] || '').trim();
        const id = (parts[1] || '').trim();
        try {
            const data = {
                contactRole: '',
                demographicContactId: '0',
                contactType
            };
            data[settings.elementId] = id;
            data[settings.elementName] = data2;
            opener.popUpData(JSON.stringify(data));
        } catch (error) {
            // Fall back to direct form field assignment when the opener has no popUpData callback.
            opener.document[settings.form].elements[settings.elementId].value = id;
            opener.document[settings.form].elements[settings.elementName].value = data2;
        }
        window.self.close();
    }

    carlosPage.on('click', {
        'procontact-search.select': (row) => {
            selectResult(row.dataset.contactKey, row.dataset.contactName);
        }
    });

    carlosPage.on('keydown', {
        'procontact-search.key': (row, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                selectResult(row.dataset.contactKey, row.dataset.contactName);
            }
        }
    });
}());
