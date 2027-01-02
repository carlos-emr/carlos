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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {
        available: '',
        removed: '',
        hideHeading: '',
        makeAllAvailable: ''
    };

    function addPreventionToBin(name) {
        const bin = document.getElementById('prevention-bin');
        if (!bin) {
            return;
        }
        bin.value = bin.value !== '' ? bin.value + ',' + name : name;
    }

    function removePreventionFromBin(itemToBeRemoved) {
        const bin = document.getElementById('prevention-bin');
        if (!bin || bin.value === '') {
            return;
        }
        const preventions = bin.value.split(',');
        if (preventions.length > 1) {
            const index = preventions.indexOf(itemToBeRemoved);
            if (index > -1) {
                preventions.splice(index, 1);
                bin.value = preventions.join(',');
            }
        } else {
            bin.value = '';
        }
    }

    function btnSaveDisplay() {
        const bin = document.getElementById('prevention-bin');
        const prop = document.getElementById('property-bin');
        const btnVoid = document.getElementById('btnVoid');
        const btnConfirm = document.getElementById('btnConfirm');
        const modalItems = document.getElementById('modalItems');
        if ((bin && bin.value !== '') || (prop && prop.value !== '')) {
            if (btnVoid) {
                btnVoid.classList.add('prevention-list-hidden');
                btnVoid.style.display = 'none';
            }
            if (btnConfirm) {
                btnConfirm.classList.remove('prevention-list-hidden');
                btnConfirm.style.display = '';
            }
        } else {
            if (btnConfirm) {
                btnConfirm.classList.add('prevention-list-hidden');
                btnConfirm.style.display = 'none';
            }
            if (btnVoid) {
                btnVoid.classList.remove('prevention-list-hidden');
                btnVoid.style.display = '';
            }
            if (modalItems) {
                modalItems.replaceChildren();
            }
        }
    }

    function indicatorDisplay(id, name) {
        const row = document.getElementById(id);
        const indicator = row ? row.querySelector('td:first-child') : null;
        if (!indicator) {
            return;
        }
        if (indicator.classList.contains('item-active')) {
            indicator.classList.remove('item-active');
            indicator.setAttribute('title', settings.removed);
            addPreventionToBin(name);
        } else {
            indicator.classList.add('item-active');
            indicator.setAttribute('title', settings.available);
            removePreventionFromBin(name);
        }
        btnSaveDisplay();
    }

    function indicatorAllDisplay(items) {
        const preventions = items.split(',');
        for (let i = 0; i < preventions.length; i++) {
            const item = preventions[i];
            const id = item.replace(/\s+/g, '').replace('[', '').replace(']', '');
            indicatorDisplay(id, item);
        }
    }

    function setModalItems() {
        const modalItems = document.getElementById('modalItems');
        const bin = document.getElementById('prevention-bin');
        if (!modalItems) {
            return;
        }
        modalItems.replaceChildren();
        if (bin && bin.value !== '') {
            const heading = document.createElement('h5');
            heading.textContent = settings.hideHeading;
            modalItems.appendChild(heading);
            const preventions = bin.value.split(',');
            for (let i = 0; i < preventions.length; i++) {
                const entry = document.createElement('div');
                entry.textContent = preventions[i];
                modalItems.appendChild(entry);
            }
        } else {
            modalItems.textContent = settings.makeAllAvailable;
        }
    }

    function resizeHostIframe() {
        // resizeIframe lives on the admin shell that frames this page. A page opened
        // standalone, or framed by a different shell, has no such function.
        try {
            if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
                parent.parent.resizeIframe(document.documentElement.scrollHeight);
            }
        } catch (ignored) {
            // Cross-origin frame access is safely ignored.
        }
    }

    carlosPage.start('prevention.listManager', (root) => {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        const prop = document.getElementById('property-bin');
        if (prop && prop.value !== '') {
            indicatorAllDisplay(prop.value);
        }
        resizeHostIframe();
    });

    carlosPage.on('click', {
        'prevention.toggleItem': (row) => {
            const name = row.dataset.preventionName || row.getAttribute('prevention-data') || '';
            indicatorDisplay(row.id, name);
        },
        'prevention.prepareModal': () => {
            try {
                if (window.parent && window.parent.document && typeof window.jQuery === 'function') {
                    window.jQuery('html, body', window.parent.document).animate({scrollTop: 230}, 'slow');
                }
            } catch (ignored) {
                // Standalone or cross-origin frames simply skip parent scrolling.
            }
            setModalItems();
        }
    });

    carlosPage.on('keydown', {
        'prevention.toggleItemKey': (row, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                const name = row.dataset.preventionName || row.getAttribute('prevention-data') || '';
                indicatorDisplay(row.id, name);
            }
        }
    });
}());
