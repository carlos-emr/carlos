/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONNewReport.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let siteProviders = {};

    function parseJson(raw, fallback) {
        if (!raw) {
            return fallback;
        }
        try {
            return JSON.parse(raw);
        } catch (err) {
            return fallback;
        }
    }

    function changeSite(sel) {
        if (!sel || !sel.form || !sel.form.providerview) {
            return;
        }
        const provSelect = sel.form.providerview;
        provSelect.length = 0;
        if (sel.value !== 'none') {
            const providers = Object.hasOwn(siteProviders, sel.value) ? siteProviders[sel.value] : [];
            for (const provider of providers) {
                const opt = document.createElement('option');
                opt.value = provider.value;
                opt.textContent = provider.text;
                provSelect.add(opt);
            }
        }
        if (sel.selectedIndex >= 0) {
            sel.style.backgroundColor = sel.options[sel.selectedIndex].style.backgroundColor;
        }
    }

    function refresh() {
        const currentUrl = window.location.href;
        const idx = currentUrl.lastIndexOf('view=1');
        if (idx > 0) {
            window.location.href = currentUrl.substring(0, idx) + 'view=0' + currentUrl.substring(idx + 6);
        } else {
            window.history.go(0);
        }
    }

    // Called by popup windows (e.g., billingONSave, billingDeleteNoAppt) via opener.refresh().
    window.refresh = refresh;

    window.carlosPage.start('billing.newReport', function (root) {
        siteProviders = parseJson(root.dataset.siteProviders, {});
        const siteSelect = root.querySelector('#site');
        const selectedProvider = root.dataset.selectedProvider || '';
        if (siteSelect && selectedProvider && selectedProvider !== 'all') {
            changeSite(siteSelect);
            const providerSelect = root.querySelector('#providerview');
            if (providerSelect) {
                providerSelect.value = selectedProvider;
            }
        }

        const table = root.querySelector('#reportTbl');
        if (table && typeof window.jQuery === 'function') {
            window.jQuery(table).DataTable({
                order: [],
                language: {
                    url: root.dataset.dtLanguageUrl || ''
                }
            });
        }
    });

    window.carlosPage.on('change', {
        'billing.newReport.changeSite': function (select) {
            changeSite(select);
        }
    });
}());
