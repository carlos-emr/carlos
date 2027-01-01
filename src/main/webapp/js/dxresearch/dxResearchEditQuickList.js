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
 * Modifications by CARLOS Contributors, 2026: derived from dxResearchEditQuickList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let codeSearchUrl = '';
    let remote = null;
    let awnd = null;

    function openPopup(name, url, width, height, returnWindow) {
        const args = 'width=' + width + ',height=' + height
            + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        remote = window.open(url, name, args);
        if (remote !== null && remote.opener === null) {
            remote.opener = self;
        }
        return returnWindow ? remote : undefined;
    }

    /** Opens the code search popup for the selected coding system and current field values. */
    function openCodeSearch() {
        const form = document.forms[0];
        if (!form) {
            return;
        }
        const t0 = encodeURIComponent(form.xml_research1.value);
        const t1 = encodeURIComponent(form.xml_research2.value);
        const t2 = encodeURIComponent(form.xml_research3.value);
        const t3 = encodeURIComponent(form.xml_research4.value);
        const t4 = encodeURIComponent(form.xml_research5.value);
        const codeType = encodeURIComponent(form.selectedCodingSystem.value);
        const url = codeSearchUrl
            + '?codeType=' + codeType
            + '&xml_research1=' + t0
            + '&xml_research2=' + t1
            + '&xml_research3=' + t2
            + '&xml_research4=' + t3
            + '&xml_research5=' + t4
            + '&demographicNo=';
        awnd = openPopup('att', url, 600, 600, true);
        if (awnd) {
            awnd.focus();
        }
    }

    carlosPage.start('dx-edit-quicklist', (container) => {
        codeSearchUrl = container.dataset.codeSearchUrl || '';
        window.focus();
        window.resizeTo(700, 500);
        const form = document.forms[0];
        if (form && form.xml_research1) {
            form.xml_research1.focus();
            form.xml_research1.select();
        }
    });

    carlosPage.on('click', {
        'dx-edit-quicklist.code-search': () => openCodeSearch()
    });
}());
