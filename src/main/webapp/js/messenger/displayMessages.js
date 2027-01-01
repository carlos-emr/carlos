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

    function updateControlsVisibility() {
        const controlGroups = Array.from(document.querySelectorAll('.action-controls'))
            .filter((el) => el.querySelector('button'));
        if (controlGroups.length === 0) {
            return;
        }
        const anyChecked = document.querySelectorAll('input[name="messageNo"]:checked').length > 0;
        const displayStyle = anyChecked ? 'inline-block' : 'none';
        controlGroups.forEach((el) => {
            el.style.display = displayStyle;
        });
    }

    function truncateRecipientLists() {
        const lengthText = 30;
        document.querySelectorAll('.recipientList').forEach((element) => {
            const text = element.textContent.trim();
            if (text.length > lengthText) {
                element.textContent = text.substring(0, lengthText).split(' ').slice(0, -1).join(' ') + '...';
            }
            element.setAttribute('title', text);
        });
    }

    function notifyOpenerOnHide(event) {
        if (event.persisted) {
            return;
        }
        const opener = carlosPage.opener();
        if (opener && typeof opener.callRefreshTabAlerts === 'function') {
            opener.callRefreshTabAlerts('oscar_new_msg');
            setTimeout(() => window.close(), 100);
        }
    }

    carlosPage.start('messenger.displayMessages', () => {
        window.focus();
        truncateRecipientLists();
        updateControlsVisibility();
        window.addEventListener('pagehide', notifyOpenerOnHide);
    });

    carlosPage.on('click', {
        'messenger.checkAll': (checkbox) => {
            const form = document.getElementById(checkbox.dataset.form || 'msgList');
            if (!form) {
                return;
            }
            const boxes = form.messageNo;
            if (boxes) {
                if (typeof boxes.length === 'undefined') {
                    boxes.checked = checkbox.checked;
                } else {
                    for (let i = 0; i < boxes.length; i += 1) {
                        boxes[i].checked = checkbox.checked;
                    }
                }
            }
            updateControlsVisibility();
        }
    });

    carlosPage.on('change', {
        'messenger.syncControls': () => {
            updateControlsVisibility();
        }
    });
}());
