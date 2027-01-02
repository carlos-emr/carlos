/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    window.carlosPage.start('report.calendarPopup', function () {
        window.focus();
    });

    window.carlosPage.on('click', {
        'report.calendarPopup.pick': function (link, event) {
            event.preventDefault();
            const formName = link.dataset.form || '';
            const fieldName = link.dataset.field || '';
            const value = (link.dataset.year || '') + '-' + (link.dataset.month || '') + '-' + (link.dataset.day || '');
            const parent = window.carlosPage.opener();
            if (parent && parent.document && formName && fieldName) {
                const targetForm = parent.document.forms[formName];
                const targetField = targetForm && targetForm.elements[fieldName];
                if (targetField) {
                    targetField.value = value;
                }
            }
            window.close();
        }
    });
}());
