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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/admin/addQueue.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function showAlert(alertBox, messageBox, isSuccess, heading, prefix, queueName, suffix) {
        if (!alertBox || !messageBox) {
            return;
        }
        alertBox.classList.remove(isSuccess ? 'alert-danger' : 'alert-success');
        alertBox.classList.add(isSuccess ? 'alert-success' : 'alert-danger');
        alertBox.style.display = 'block';

        const strong = document.createElement('strong');
        strong.textContent = heading || '';

        const parts = [strong, document.createTextNode(' ' + (prefix || ''))];
        if (queueName !== null && queueName !== undefined) {
            const emphasized = document.createElement('em');
            emphasized.textContent = queueName;
            parts.push(document.createTextNode(' '), emphasized);
        }
        if (suffix) {
            parts.push(document.createTextNode(' ' + suffix));
        }
        messageBox.replaceChildren(...parts);
    }

    async function submitQueue(root) {
        const input = document.getElementById('newQueueName');
        const alertBox = document.getElementById('addQueueAlert');
        const messageBox = document.getElementById('addQueueSuccessMsg');
        if (!root || !input || !alertBox || !messageBox) {
            return;
        }

        const queueName = input.value.trim();
        const data = root.dataset;

        if (queueName === 'default') {
            showAlert(alertBox, messageBox, false, data.msgError, data.msgDefaultQueueError, null, '');
            return;
        }
        if (queueName.length === 0) {
            showAlert(alertBox, messageBox, false, data.msgError, data.msgEmptyQueue, null, '');
            return;
        }

        try {
            const response = await carlosPage.send(data.addQueueUrl, {newQueueName: queueName});
            const payload = await response.json();
            if (payload && payload.addNewQueue === true) {
                showAlert(alertBox, messageBox, true, data.msgSuccess, data.msgQueueAddedPrefix,
                    queueName, data.msgQueueAddedSuffix);
                input.value = '';
            } else {
                showAlert(alertBox, messageBox, false, data.msgError, data.msgQueueNotAddedPrefix,
                    queueName, data.msgQueueNotAddedSuffix);
            }
        } catch (_err) {
            showAlert(alertBox, messageBox, false, data.msgError, data.msgQueueContactPrefix,
                queueName, data.msgQueueContactSuffix);
        }
    }

    carlosPage.start('admin.addQueue', (root) => {
        if (root.dataset.documentTitle) {
            document.title = root.dataset.documentTitle;
        }
    });

    carlosPage.on('click', {
        'admin.addQueue.add': () => {
            submitQueue(document.getElementById('addQueuePage'));
        }
    });

    carlosPage.on('submit', {
        'admin.addQueue.submit': (_form, event) => {
            event.preventDefault();
            submitQueue(document.getElementById('addQueuePage'));
        }
    });
}());
