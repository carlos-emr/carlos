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
 * Modifications by CARLOS Contributors, 2026: derived from TeleplanSubmission.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let checkSubmitFlg = false;
    // One click sends one upload (issue #7011). The server refuses a batch already sent, and refuses at once a
    // second Send of a batch another Send is still uploading; this only stops a double click from asking twice
    // and shows that the upload is on its way, which can take a while.
    let teleplanSendStarted = false;
    let sendAction = '';
    let shownYear = '';

    carlosPage.start('billing.teleplan.submission', function (container) {
        sendAction = container.dataset.sendAction || '';
        shownYear = container.dataset.year || '';
    });

    function resetTeleplanSend() {
        teleplanSendStarted = false;
        const links = document.querySelectorAll('[data-send-label]');
        for (let i = 0; i < links.length; i++) {
            links[i].textContent = links[i].getAttribute('data-send-label');
            links[i].removeAttribute('data-send-label');
            links[i].removeAttribute('aria-disabled');
        }
    }

    // Send again (reconciledAttempt set) is offered only beside an upload CARLOS could not confirm; it names that
    // upload, and the user first confirms that MSP did not receive it.
    function sendTeleplanFile(id, link, reconciledAttempt) {
        if (teleplanSendStarted) {
            return;
        }
        const question = link ? link.getAttribute('data-confirm') : null;
        if (question && !window.confirm(question)) {
            return;
        }
        const container = link && typeof link.closest === 'function'
            ? link.closest('[data-send-action]')
            : null;
        const action = (container && container.dataset.sendAction) || sendAction;
        const year = (container && container.dataset.year) || shownYear;
        teleplanSendStarted = true;
        if (link) {
            link.setAttribute('data-send-label', link.textContent);
            link.textContent = 'Sending\u2026';
            link.setAttribute('aria-disabled', 'true');
        }
        const form = document.createElement('form');
        form.method = 'post';
        form.action = action;
        // The list's year, so the page that reports the Send shows the same list, the batch and its Send again on it.
        const fields = {id: id, year: year};
        if (reconciledAttempt) {
            fields.reconciledAttempt = reconciledAttempt;
        }
        for (const key in fields) {
            if (Object.prototype.hasOwnProperty.call(fields, key)) {
                const input = document.createElement('input');
                input.type = 'hidden';
                input.name = key;
                input.value = fields[key];
                form.appendChild(input);
            }
        }
        document.body.appendChild(form);
        // carlosSubmitForm attaches the CSRF token, which CSRFGuard cannot inject
        // into a runtime-built form in time (#4130). If no token can be had nothing was sent, so Send works again.
        carlosSubmitForm(form).catch(resetTeleplanSend);
    }

    carlosPage.on('submit', {
        'billing.teleplan.checkSubmit': function (form, event) {
            if (checkSubmitFlg) {
                event.preventDefault();
                return;
            }
            checkSubmitFlg = true;
            if (form.Submit) {
                form.Submit.disabled = true;
            }
        }
    });

    carlosPage.on('click', {
        'billing.teleplan.showArchive': function (control, event) {
            event.preventDefault();
            const targetId = control.dataset.target;
            const layer = targetId ? document.getElementById(targetId) : null;
            if (layer && layer.style) {
                layer.style.visibility = 'visible';
            }
        },
        'billing.teleplan.send': function (button) {
            sendTeleplanFile(button.dataset.batchId, button, button.dataset.reconciledAttempt || undefined);
        }
    });

    // Back from the result page can show this page from the browser's cache with the click still recorded. A
    // reload could post a Send again, so the link is restored instead; the server refuses a batch already sent.
    window.addEventListener('pageshow', function (event) {
        if (event.persisted) {
            resetTeleplanSend();
        }
    });
}());
