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

    let settings;

    function toggleNode(node) {
        const table = node.parentElement ? node.parentElement.querySelector(':scope > table') : null;
        const img = node.querySelector('img');
        if (!table || !img) {
            return;
        }
        const hidden = table.classList.toggle('msg-tree-hidden');
        img.src = hidden ? settings.plusIconSrc : settings.minusIconSrc;
        node.setAttribute('aria-expanded', hidden ? 'false' : 'true');
    }

    function setAllExpanded(expanded) {
        const root = document.getElementById('tblRoot');
        if (!root) {
            return;
        }
        root.querySelectorAll('span.treeNode').forEach((node) => {
            const table = node.parentElement ? node.parentElement.querySelector(':scope > table') : null;
            const img = node.querySelector('img');
            if (!table || !img) {
                return;
            }
            table.classList.toggle('msg-tree-hidden', !expanded);
            img.src = expanded ? settings.minusIconSrc : settings.plusIconSrc;
            node.setAttribute('aria-expanded', expanded ? 'true' : 'false');
        });
    }

    carlosPage.start('messenger.attachmentTree', (root) => {
        settings = JSON.parse(root.dataset.settings);
    });

    carlosPage.on('click', {
        'messenger.toggleTree': (node, event) => {
            if (event.target && event.target.matches('input[type="checkbox"]')) {
                return;
            }
            toggleNode(node);
        },
        'messenger.stopBubble': (_control, event) => {
            event.stopPropagation();
        },
        'messenger.expandAll': (control, event) => {
            event.preventDefault();
            setAllExpanded(true);
        },
        'messenger.collapseAll': (control, event) => {
            event.preventDefault();
            setAllExpanded(false);
        },
        'messenger.closeAttachment': () => {
            if (!settings.closeConfirm || window.confirm(settings.closeConfirm)) {
                (window.top || window).close();
            }
        }
    });

    carlosPage.on('keydown', {
        'messenger.toggleTreeKey': (node, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                toggleNode(node);
            }
        }
    });
}());
