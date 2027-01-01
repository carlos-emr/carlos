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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function writeToParent(keyword, demographicNo) {
        const opener = carlosPage.opener();
        if (!opener || !opener.document || !opener.document.forms || !opener.document.forms[0]) {
            return;
        }
        const targetForm = opener.document.forms[0];
        if (targetForm.demographic_no) {
            targetForm.demographic_no.value = demographicNo;
        }
        if (targetForm.selectedDemo) {
            targetForm.selectedDemo.value = keyword;
        }
        if (targetForm.keyword) {
            targetForm.keyword.value = '';
            targetForm.keyword.focus();
        }
    }

    carlosPage.start('messenger.msgSearchDemo', (root) => {
        const chosenDemographicNo = root.dataset.demographicNo || '';
        const keyword = root.dataset.keyword || '';
        const firstSearch = (root.dataset.firstSearch || '').toLowerCase() === 'true';

        if (chosenDemographicNo !== '' && chosenDemographicNo !== 'null') {
            writeToParent(keyword, chosenDemographicNo);
            window.close();
            return;
        }
        if (firstSearch && document.titlesearch) {
            document.titlesearch.submit();
        }
    });

    carlosPage.on('click', {
        'messenger.searchInactive': () => {
            if (document.titlesearch) {
                document.titlesearch.ptstatus.value = 'inactive';
                document.titlesearch.submit();
            }
        },
        'messenger.searchAll': () => {
            if (document.titlesearch) {
                document.titlesearch.ptstatus.value = '';
                document.titlesearch.submit();
            }
        }
    });
}());
