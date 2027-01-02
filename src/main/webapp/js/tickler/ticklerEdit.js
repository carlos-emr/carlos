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

    let settings = {demographicNo: '', messages: {}};
    let currentLoadHandler = null;
    let currentErrorHandler = null;

    function msg(key) {
        return (settings.messages && settings.messages[key]) || '';
    }

    function addTime(num, type) {
        let currentDate = new Date();
        if (type === 'months') {
            currentDate = CarlosTicklerCalendar.offset(currentDate, num, 0);
        } else {
            currentDate.setDate(currentDate.getDate() + num);
        }
        const year = currentDate.getFullYear();
        const month = String(currentDate.getMonth() + 1).padStart(2, '0');
        const day = String(currentDate.getDate()).padStart(2, '0');
        document.serviceform.xml_appointment_date.value = year + '-' + month + '-' + day;
    }

    function addQuickPick() {
        const quickPickDiv = document.getElementById('quickPickDateOptions');
        if (!quickPickDiv) {
            return;
        }
        quickPickDiv.replaceChildren();
        for (let i = 0; i < 40; i++) {
            const linkButton = document.createElement('a');
            linkButton.href = '#';
            const group = Math.floor(i / 10);
            const value = (i % 10) + 1;
            let amount = value;
            let unit = 'days';
            if (group === 0) {
                linkButton.textContent = value + 'd';
            } else if (group === 1) {
                linkButton.textContent = value + 'w';
                amount = value * 7;
            } else if (group === 2) {
                linkButton.textContent = value + 'm';
                unit = 'months';
            } else {
                linkButton.textContent = value + 'y';
                amount = value * 12;
                unit = 'months';
            }
            linkButton.addEventListener('click', function (event) {
                event.preventDefault();
                addTime(amount, unit);
            });
            quickPickDiv.appendChild(linkButton);
        }
    }

    function enableSubmitButtons() {
        const btn = document.querySelector('.action-bar-bottom [name="updateTickler"]');
        if (btn) {
            btn.disabled = false;
        }
    }

    function isValidDate(value) {
        const dateWrapper = new Date(value);
        return !Number.isNaN(dateWrapper.getDate());
    }

    function validateDate(form) {
        if (form.xml_appointment_date.value === '' || !isValidDate(form.xml_appointment_date.value)) {
            CarlosTicklerValidation.show(msg('msgMissingDate'));
            return false;
        }
        return true;
    }

    function updateTickler(form) {
        CarlosTicklerValidation.reset();
        if (!validateDate(form)) {
            return false;
        }
        const btn = document.querySelector('.action-bar-bottom [name="updateTickler"]');
        if (btn) {
            btn.disabled = true;
        }

        let submitTimeout;
        let iframe = document.getElementById('ticklerEditFrame');
        if (!iframe) {
            iframe = document.createElement('iframe');
            iframe.id = 'ticklerEditFrame';
            iframe.name = 'ticklerEditFrame';
            iframe.style.display = 'none';
            document.body.appendChild(iframe);
        }
        if (currentErrorHandler) {
            iframe.removeEventListener('error', currentErrorHandler);
        }
        currentErrorHandler = function () {
            console.error('[ticklerEdit] iframe network error during form submission');
            alert(msg('errorNetworkFailed'));
            enableSubmitButtons();
        };
        iframe.addEventListener('error', currentErrorHandler);

        if (currentLoadHandler) {
            iframe.removeEventListener('load', currentLoadHandler);
        }
        currentLoadHandler = function () {
            clearTimeout(submitTimeout);
            try {
                if (iframe.contentWindow.location.href === 'about:blank') {
                    return;
                }
            } catch (e) {
                console.error('[ticklerEdit] iframe cross-origin access blocked - possible session expiry:', e);
                alert(msg('errorSessionExpired'));
                enableSubmitButtons();
                return;
            }
            const doc = iframe.contentDocument;
            if (doc && doc.getElementById('carlos-permission-denied')) {
                CarlosTicklerValidation.show(msg('permissionDenied'));
                enableSubmitButtons();
                return;
            }
            if (doc && doc.getElementById('tickler-edit-attachments-refused')) {
                CarlosTicklerValidation.show(msg('attachmentsError'));
                enableSubmitButtons();
                return;
            }
            // Someone else changed the task after this popup opened: keep Update disabled.
            if (doc && doc.getElementById('tickler-edit-stale')) {
                CarlosTicklerValidation.show(msg('staleError'));
                alert(msg('staleError'));
                return;
            }
            if (!doc || !doc.getElementById('tickler-edit-ok')) {
                console.error('[ticklerEdit] Server did not return expected success response (missing #tickler-edit-ok)');
                alert(msg('errorSaveFailed'));
                enableSubmitButtons();
                return;
            }
            const opener = carlosPage.opener();
            try {
                if (opener && typeof opener.reloadNav === 'function') {
                    opener.reloadNav('tickler');
                }
            } catch (e) {
                console.error('[ticklerEdit] Failed to call opener.reloadNav:', e);
            }
            try {
                ['all', settings.demographicNo].forEach(function (scope) {
                    const bc = new BroadcastChannel('carlos_tickler_refresh_' + scope);
                    bc.postMessage({action: 'refresh'});
                    bc.close();
                });
            } catch (e) {
                console.error('[ticklerEdit] BroadcastChannel broadcast failed:', e);
                try {
                    if (opener) {
                        opener.location.reload();
                    }
                } catch (fallbackErr) {
                    console.warn('[ticklerEdit] Could not reload opener - user may need to refresh manually:', fallbackErr);
                }
            }
            setTimeout(function () {
                window.close();
            }, 500);
        };
        iframe.addEventListener('load', currentLoadHandler);

        form.target = 'ticklerEditFrame';
        form.submit();
        submitTimeout = setTimeout(function () {
            console.error('[ticklerEdit] Form submission timed out after 30s');
            alert(msg('errorSaveFailed'));
            enableSubmitButtons();
        }, 30000);
        return true;
    }

    carlosPage.start('tickler.edit', function (root) {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        addQuickPick();
    });

    carlosPage.on('click', {
        'tickler.pasteMessageText': function () {
            const select = document.serviceform.suggestedText;
            if (select && select.selectedIndex >= 0) {
                document.serviceform.newMessage.value = select.options[select.selectedIndex].text;
            }
        },
        'tickler.today': function () {
            addTime(0, 'days');
        },
        'tickler.update': function (button) {
            updateTickler(button.form);
        }
    });
}());
