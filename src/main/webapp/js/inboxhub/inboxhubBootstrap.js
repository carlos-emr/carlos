/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/web/inboxhub/Inboxhub.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/* global carlosPage, inboxhubPatients, retryInboxhubPage, fetchInboxhubDataByMode */

const inboxhubConfig = (typeof document !== 'undefined' && document.currentScript)
    ? (document.currentScript.dataset || {})
    : {};
var ctx = inboxhubConfig.contextPath !== undefined
    ? inboxhubConfig.contextPath
    : (typeof window !== 'undefined' && typeof window.ctx === 'string' ? window.ctx : '');
var contextpath = inboxhubConfig.contextPath !== undefined
    ? inboxhubConfig.contextPath
    : (typeof window !== 'undefined' && typeof window.contextpath === 'string' ? window.contextpath : ctx);
var providerNo = inboxhubConfig.providerNo !== undefined
    ? inboxhubConfig.providerNo
    : (typeof window !== 'undefined' && typeof window.providerNo === 'string' ? window.providerNo : '');
const inboxContextPath = ctx;
const inboxSearchLabel = inboxhubConfig.searchLabel || '';
var listModeLabel = inboxhubConfig.listModeLabel || '';
var previewModeLabel = inboxhubConfig.previewModeLabel || '';

/**
 * Toggles the inbox search sidebar between collapsed (hidden) and expanded.
 * The narrow toggle strip remains visible and shows an arrow indicator.
 * Collapsed by default to maximize the results table area.
 */
function toggleInboxSidebar() {
    var sidebar = document.getElementById('inbox-sidebar');
    var toggle = document.getElementById('inbox-sidebar-toggle');
    if (sidebar.style.display === 'none') {
        sidebar.style.display = '';
        inboxhubPatients.open();
        toggle.textContent = '\u25C0 ' + inboxSearchLabel;
    } else {
        sidebar.style.display = 'none';
        inboxhubPatients.close();
        toggle.textContent = '\u25B6 ' + inboxSearchLabel;
    }
}

if (typeof carlosPage !== 'undefined') {
    carlosPage.on('click', {
        'inboxhub.toggle-sidebar': () => toggleInboxSidebar(),
        'inboxhub.retry-page': () => retryInboxhubPage(),
        'inboxhub.close': () => {
            if (window.opener) {
                window.close();
            } else {
                window.history.back();
            }
        }
    });
}
