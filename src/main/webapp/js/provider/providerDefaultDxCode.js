/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerDefaultDxCode.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let remote = null;

    function openDxSearch(trigger) {
        const form = trigger.closest('form') || document.forms[0];
        const fieldName = trigger.dataset.field || 'dxCode';
        const searchUrl = trigger.dataset.searchUrl;
        if (!form || !searchUrl) {
            return;
        }
        const field = form.elements[fieldName];
        const value = field ? field.value : '';
        const name2 = "document.forms[0].elements['" + fieldName + "'].value";
        const url = searchUrl + '?name=' + encodeURIComponent(value)
            + '&search=&name2=' + encodeURIComponent(name2);
        remote = window.open(url, 'att',
            'width=600,height=600,resizable=yes,scrollbars=yes,status=0,top=60,left=30');
        if (remote) {
            remote.focus();
        }
    }

    carlosPage.on('dblclick', {
        'provider.dxCodeSearch': (field) => {
            openDxSearch(field);
        }
    });

    carlosPage.on('click', {
        'provider.dxCodeSearch': (control, event) => {
            event.preventDefault();
            openDxSearch(control);
        }
    });
}());
