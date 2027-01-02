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
 */
/**
 * Client-side behavior for the BC antenatal provider name lookup popup (formbcarpg1namepopup).
 */
(function () {
    'use strict';

    const SAFE_FIELD_NAME = /^[A-Za-z0-9_]+$/;
    let targetFieldName = 'pg1_priCare';

    function selectProvider(value) {
        const current = new URL(window.location.href);
        const target = carlosPage.opener();
        if (current.searchParams.get('nativeProvider') === '1') {
            try {
                if (target?.receiveNativeProvider?.(window, value)) {
                    window.close();
                    return;
                }
            } catch {
                // A closed or navigated editor cannot receive this selection.
            }
            window.alert('The provider could not be filled. Review the field and reopen the lookup or enter the name manually.');
            return;
        }
        if (target) {
            const form = target.document?.forms?.[0];
            if (form && SAFE_FIELD_NAME.test(targetFieldName)) {
                const field = targetFieldName === 'pg1_priCare'
                    ? form.elements?.namedItem('pg1_priCare')
                    : form.elements?.namedItem(targetFieldName);
                if (field) {
                    field.value = value;
                }
            }
            if (typeof target.recheckForm === 'function') {
                target.recheckForm();
            }
        }
        window.close();
    }

    carlosPage.start('bcar-name-popup', (body) => {
        window.focus();
        const table = document.getElementById('provider-list');
        targetFieldName = body.dataset.fieldName || 'pg1_priCare';
        if (!table) {
            return;
        }
        const current = new URL(window.location.href);
        for (const link of table.querySelectorAll('th a')) {
            const url = new URL(link.href);
            for (const key of ['fieldname', 'nativeProvider', 'demographic_no', 'demographicNo']) {
                if (current.searchParams.has(key)) {
                    url.searchParams.set(key, current.searchParams.get(key));
                }
            }
            link.href = url.href;
        }
        const order = current.searchParams.get('orderby');
        if (order !== 'first_name' && order !== 'last_name') {
            return;
        }
        const column = order === 'last_name' ? 1 : 0;
        const collator = new Intl.Collator(undefined, {sensitivity: 'base'});
        const label = (row) => row.cells[column].textContent.trim();
        const rows = Array.from(table.rows).slice(1);
        rows.sort((a, b) => collator.compare(label(a), label(b)));
        table.tBodies[0].append(...rows);
    });

    carlosPage.on('click', {
        'bcar-name-popup.select': (row) => {
            selectProvider(row.dataset.providerName || '');
        }
    });

    carlosPage.on('keydown', {
        'bcar-name-popup.keydown': (row, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                row.click();
            }
        }
    });
}());
