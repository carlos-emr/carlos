/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Derived from WEB-INF/jsp/oscarMDS/Page.jsp.
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'mds.page.forward': (button) => {
            if (typeof window.submitForward === 'function') {
                window.submitForward(button.dataset.searchProviderNo || '', button.dataset.status || '');
            }
        },
        'mds.page.file': (button) => {
            if (typeof window.submitFile === 'function') {
                window.submitFile(button.dataset.searchProviderNo || '', button.dataset.status || '');
            }
        },
        'mds.page.checkAll': (checkbox) => {
            if (typeof window.checkAllLabs === 'function') {
                window.checkAllLabs(checkbox.dataset.formId || 'lab_form');
            }
        },
        'mds.page.openReport': (link, event) => {
            event.preventDefault();
            if (typeof window.reportWindow === 'function') {
                window.reportWindow(link.href);
            }
        }
    });
}());
