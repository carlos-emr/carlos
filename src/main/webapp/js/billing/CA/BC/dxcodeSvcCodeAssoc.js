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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/dxcode_svccode_assoc.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openSearchWindow(name, url, width, height) {
        const args = 'width=' + width + ',height=' + height + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        const remote = window.open(url, name, args);
        if (remote) {
            if (remote.opener === null) {
                remote.opener = window.self;
            }
            remote.focus();
        }
    }

    carlosPage.on('click', {
        'billing.bc.dxAssoc.searchService': function (link, event) {
            event.preventDefault();
            const form = document.forms.bcCodeAssociationForm;
            const t0 = encodeURIComponent(form ? form.xml_other1.value : '');
            const baseUrl = link.dataset.searchUrl || '';
            openSearchWindow('att', baseUrl + '?name=' + t0 + '&formName=bcCodeAssociationForm&formElement=xml_other1', 820, 660);
        },
        'billing.bc.dxAssoc.searchDx': function (link, event) {
            event.preventDefault();
            const form = document.forms.bcCodeAssociationForm;
            const t0 = encodeURIComponent(form ? form.xml_diagnostic_detail1.value : '');
            const t1 = encodeURIComponent(form ? form.xml_diagnostic_detail2.value : '');
            const t2 = encodeURIComponent(form ? form.xml_diagnostic_detail3.value : '');
            const baseUrl = link.dataset.searchUrl || '';
            openSearchWindow('att', baseUrl + '?name=' + t0 + '&name1=' + t1 + '&name2=' + t2 + '&formName=bcCodeAssociationForm', 600, 600);
        }
    });
}());
