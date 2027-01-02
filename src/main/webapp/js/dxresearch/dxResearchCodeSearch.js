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
 * Modifications by CARLOS Contributors, 2026: derived from dxResearchCodeSearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    /**
     * Attaches up to 5 checked codes from the search results to the opener's
     * research form fields (xml_research1 through xml_research5), then closes
     * this popup. Handles zero, single-checkbox, and NodeList cases.
     */
    function attachSelectedCodes() {
        const openerWin = carlosPage.opener();
        if (!openerWin || !openerWin.document || !openerWin.document.forms[0]) {
            window.close();
            return;
        }
        const fields = ['xml_research1', 'xml_research2', 'xml_research3', 'xml_research4', 'xml_research5'];
        const openerForm = openerWin.document.forms[0];
        // Clear all research fields to avoid leaving stale codes from a previous selection.
        for (const field of fields) {
            openerForm[field].value = '';
        }
        const checkboxes = document.codeSearchForm ? document.codeSearchForm.searchCodes : null;
        if (!checkboxes) {
            window.close();
            return;
        }
        if (checkboxes.length === undefined) {
            if (checkboxes.checked) {
                openerForm.xml_research1.value = checkboxes.value;
            }
        } else {
            let slot = 0;
            for (const box of checkboxes) {
                if (box.checked) {
                    if (slot < fields.length) {
                        openerForm[fields[slot]].value = box.value;
                        slot++;
                    } else {
                        break;
                    }
                }
            }
        }
        window.close();
    }

    carlosPage.on('click', {
        'dx-code-search.confirm': () => attachSelectedCodes()
    });
}());
