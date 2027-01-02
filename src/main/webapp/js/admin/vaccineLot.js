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
 * Modifications by CARLOS Contributors, 2026: derived from admin/lotnr*.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function requireBothFields(form, event) {
        const prevention = form.elements.prevention;
        const lotnr = form.elements.lotnr;
        if (!prevention || !lotnr || prevention.value.trim() === '' || lotnr.value.trim() === '') {
            window.alert(form.dataset.missingParams || '');
            event.preventDefault();
        }
    }

    carlosPage.start('admin.lotnr.addForm', (form) => {
        if (form.elements.prevention) {
            form.elements.prevention.focus();
        }
    });

    carlosPage.start('admin.lotnr.deleteForm', (form) => {
        if (form.elements.prevention) {
            form.elements.prevention.focus();
            form.elements.prevention.select();
        }
    });

    carlosPage.start('admin.lotnr.searchForm', (form) => {
        if (form.elements.keyword) {
            form.elements.keyword.focus();
            form.elements.keyword.select();
        }
    });

    carlosPage.on('submit', {
        'admin.lotnr.validateAdd': requireBothFields,
        'admin.lotnr.validateDelete': requireBothFields,
        'admin.lotnr.lowercaseKeyword': (form) => {
            if (form.elements.keyword) {
                form.elements.keyword.value = form.elements.keyword.value.toLowerCase();
            }
        }
    });

    carlosPage.on('click', {
        'admin.lotnr.focusKeyword': (control) => {
            if (control.form && control.form.elements.keyword) {
                control.form.elements.keyword.focus();
            }
        }
    });
}());
