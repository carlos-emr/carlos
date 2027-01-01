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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerencountersingle.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isSafeUrl(url) {
        const trimmed = typeof url === 'string' ? url.trim() : '';
        if (!trimmed || trimmed.startsWith('//') || trimmed.startsWith('/\\') || trimmed.startsWith('\\\\') || /[\r\n]/.test(trimmed)) {
            return false;
        }
        const lower = trimmed.toLowerCase();
        if (lower.startsWith('http://') || lower.startsWith('https://')) {
            return true;
        }
        const colon = trimmed.indexOf(':');
        if (colon < 0) {
            return true;
        }
        const match = trimmed.match(/[/?#]/);
        return match !== null && colon > match.index;
    }

    carlosPage.start('provider.encounterSingle', () => {
        window.focus();
    });

    carlosPage.on('click', {
        'provider.openAttachment': (control) => {
            const url = control.dataset.url;
            if (isSafeUrl(url) && typeof window.popupPage === 'function') {
                window.popupPage(600, 800, url);
            }
        },
        'provider.printPreview': (control) => {
            const url = control.dataset.url;
            if (isSafeUrl(url) && typeof window.popupPage === 'function') {
                window.popupPage(600, 800, url);
            }
        }
    });
}());
