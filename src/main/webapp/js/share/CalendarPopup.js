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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const FORBIDDEN_FIELD_NAMES = new Set([
        '__proto__', 'constructor', 'prototype', 'item', 'namedItem', 'length', 'toString', 'valueOf'
    ]);

    let config = { urlFrom: '', param: '', formIndex: '', fieldName: '' };

    function typeInDate(year1, month1, day1, target) {
        const formattedDate = year1 + '-' + month1 + '-' + day1;
        const targetOpener = typeof carlosPage !== 'undefined' && typeof carlosPage.opener === 'function'
            ? carlosPage.opener() : opener;
        if (target && target.fieldName) {
            if (targetOpener && targetOpener.document && targetOpener.document.forms
                    && !FORBIDDEN_FIELD_NAMES.has(target.fieldName)) {
                const targetForm = targetOpener.document.forms[Number(target.formIndex)];
                if (targetForm && targetForm.elements && typeof targetForm.elements.namedItem === 'function') {
                    const targetField = targetForm.elements.namedItem(target.fieldName);
                    if (targetField && typeof targetField === 'object' && 'value' in targetField) {
                        targetField.value = formattedDate;
                    }
                }
            }
        } else if (target && target.urlFrom && targetOpener) {
            targetOpener.location.href = target.urlFrom
                + '?year=' + encodeURIComponent(year1)
                + '&month=' + encodeURIComponent(month1)
                + '&day=' + encodeURIComponent(day1)
                + (target.param || '');
        }
        self.close();
    }

    carlosPage.start('share.calendarPopup', (root) => {
        config = {
            urlFrom: root.dataset.urlFrom || '',
            param: root.dataset.param || '',
            formIndex: root.dataset.formIndex || '',
            fieldName: root.dataset.fieldName || ''
        };
        if (typeof setfocus === 'function') {
            setfocus();
        }
    });

    carlosPage.on('click', {
        'share.calendarPopup.pick': (link, event) => {
            event.preventDefault();
            typeInDate(link.dataset.year, link.dataset.month, link.dataset.day, config);
        }
    });
}());
