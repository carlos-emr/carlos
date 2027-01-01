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
 * Modifications by CARLOS Contributors, 2026: derived from dxQuickList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Plain DOM delegation keeps this fragment self-contained in both finished
    // pages (dxResearch.jsp) and unfinished pages that do not load carlosPage.js.
    if (window.__carlosDxQuickListBound) {
        return;
    }
    window.__carlosDxQuickListBound = true;

    function initQuickListDialog() {
        const trigger = document.getElementById('dxQuickListOpen');
        const dialog = document.getElementById('dxQuickListDialog');
        if (!trigger || !dialog || dialog.dataset.dxQuickListReady === 'true') {
            return;
        }
        dialog.dataset.dxQuickListReady = 'true';
        const frame = dialog.querySelector('iframe');
        const closeButton = dialog.querySelector('button');

        // Key events inside the menu do not bubble to the parent dialog.
        function handleMenuKey(event) {
            if (event.key === 'Escape' && !event.defaultPrevented && dialog.open) {
                event.preventDefault();
                dialog.close();
            }
        }

        if (frame) {
            frame.addEventListener('load', function () {
                if (frame.contentDocument) {
                    frame.contentDocument.addEventListener('keydown', handleMenuKey);
                }
            });
        }
        trigger.addEventListener('click', function () {
            if (typeof dialog.showModal !== 'function') {
                window.open(trigger.dataset.url, '_blank', 'noopener');
                return;
            }
            // Load the permission-checked standalone page only when requested.
            if (frame && !frame.hasAttribute('src')) {
                frame.src = trigger.dataset.url;
            }
            dialog.showModal();
        });
        if (closeButton) {
            closeButton.addEventListener('click', function () {
                dialog.close();
            });
        }
        dialog.addEventListener('close', function () {
            trigger.focus();
        });
    }

    document.addEventListener('change', function (event) {
        const target = event.target;
        if (!(target instanceof Element)) {
            return;
        }
        const select = target.closest('[data-dx-quicklist-select]');
        if (!select) {
            return;
        }
        const baseUrl = select.dataset.setupUrl || 'setupDxResearch';
        const demographicNo = select.dataset.demographicNo || '';
        const providerNo = select.dataset.providerNo || '';
        location.href = baseUrl
            + '?demographicNo=' + encodeURIComponent(demographicNo)
            + '&quickList=' + encodeURIComponent(select.value)
            + '&providerNo=' + encodeURIComponent(providerNo);
    });

    document.addEventListener('click', function (event) {
        const target = event.target;
        if (!(target instanceof Element)) {
            return;
        }
        const link = target.closest('[data-dx-quicklist-add]');
        if (!link) {
            return;
        }
        event.preventDefault();
        const code = link.dataset.code || '';
        const type = link.dataset.type || '';
        const addEvent = new CustomEvent('carlos:dx-quicklist-add', {
            bubbles: true,
            cancelable: true,
            detail: {code: code, type: type}
        });
        const unhandled = link.dispatchEvent(addEvent);
        // Support unfinished host pages that still expose global submitform().
        if (unhandled && typeof window.submitform === 'function') {
            window.submitform(code, type);
        }
    });

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initQuickListDialog);
    } else {
        initQuickListDialog();
    }
}());
