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
 * Derived from WEB-INF/jsp/oscarMDS/Search.jsp.
 */
(function () {
    'use strict';

    window.readOnly = false;

    carlosPage.start('mds.search', (form) => {
        const providerSearchUrl = form.dataset.providerSearchUrl || '';
        const $prov = window.jQuery('#autocompleteprov');
        if ($prov.length && providerSearchUrl) {
            $prov.autocomplete({
                source: (req, res) => {
                    const url = providerSearchUrl + '?' + new URLSearchParams({term: req.term}).toString();
                    carlosPage.get(url)
                        .then((response) => response.json())
                        .then(res)
                        .catch(() => res([]));
                },
                minLength: 2,
                focus: (event, ui) => {
                    $prov.val(ui.item.label);
                    return false;
                },
                select: (event, ui) => {
                    $prov.val(ui.item.label);
                    window.jQuery('#provfind').val(ui.item.value);
                    return false;
                }
            });
        }
    });

    carlosPage.on('submit', {
        'mds.search.check': (form, event) => {
            if (typeof window.check_date === 'function') {
                if (!window.check_date('startDate') || !window.check_date('endDate')) {
                    event.preventDefault();
                    return;
                }
            }
            const provfind = window.jQuery('#provfind');
            if ((provfind.val() || '').trim() === '') {
                provfind.val('-1');
            }
        }
    });

    carlosPage.on('dblclick', {
        'mds.search.clearRadio': (radio) => {
            radio.checked = false;
        }
    });
}());
