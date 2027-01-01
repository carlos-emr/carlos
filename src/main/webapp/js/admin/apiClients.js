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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/admin/api/clients.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function config() {
        const root = document.getElementById('apiClientsPage');
        return root ? root.dataset : {};
    }

    function actionButton(actionName, idAttribute, idValue, iconUrl, title) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'btn btn-link p-0 border-0';
        button.dataset.onClick = actionName;
        button.setAttribute(idAttribute, String(idValue));
        const img = document.createElement('img');
        img.src = iconUrl || '';
        img.alt = title || '';
        img.title = title || '';
        img.setAttribute('border', '0');
        button.appendChild(img);
        return button;
    }

    function appendTextCell(row, value) {
        const cell = document.createElement('td');
        cell.textContent = value === null || value === undefined ? '' : String(value);
        row.appendChild(cell);
    }

    async function listClients() {
        const tbody = document.querySelector('#clientTable tbody');
        if (!tbody) {
            return;
        }
        const cfg = config();
        tbody.replaceChildren();
        try {
            const response = await carlosPage.get(cfg.listClientsUrl);
            const data = await response.json();
            for (const client of data) {
                const row = document.createElement('tr');
                appendTextCell(row, client.name);
                appendTextCell(row, client.key);
                appendTextCell(row, client.uri);
                appendTextCell(row, client.lifetime);
                const actionCell = document.createElement('td');
                actionCell.appendChild(actionButton('admin.apiClients.deleteClient', 'data-client-id',
                    client.id, cfg.deleteIconUrl, cfg.deleteTitle));
                row.appendChild(actionCell);
                tbody.appendChild(row);
            }
        } catch (_err) {
            window.alert('Failed to load clients.');
        }
    }

    async function listTokens() {
        const tbody = document.querySelector('#tokenTable tbody');
        if (!tbody) {
            return;
        }
        const cfg = config();
        tbody.replaceChildren();
        try {
            const response = await carlosPage.get(cfg.listTokensUrl);
            const data = await response.json();
            for (const token of data) {
                const row = document.createElement('tr');
                appendTextCell(row, token.id);
                appendTextCell(row, token.lifetime);
                appendTextCell(row, token.issued);
                appendTextCell(row, token.providerNo);
                const actionCell = document.createElement('td');
                actionCell.appendChild(actionButton('admin.apiClients.revokeToken', 'data-token-id',
                    token.id, cfg.deleteIconUrl, cfg.revokeTitle));
                row.appendChild(actionCell);
                tbody.appendChild(row);
            }
        } catch (_err) {
            window.alert('Failed to load tokens.');
        }
    }

    async function revokeToken(id) {
        const cfg = config();
        try {
            const response = await carlosPage.send(cfg.revokeTokenUrl, {id: id});
            const result = await response.json();
            if (result.success) {
                await listTokens();
            } else {
                window.alert(result.error);
            }
        } catch (_err) {
            window.alert('Failed to revoke token.');
        }
    }

    async function deleteClient(id) {
        const cfg = config();
        try {
            const response = await carlosPage.send(cfg.deleteClientUrl, {id: id});
            const result = await response.json();
            if (result.success) {
                await listClients();
                await listTokens();
            } else {
                window.alert(result.error);
            }
        } catch (_err) {
            window.alert('Failed to delete client.');
        }
    }

    async function addClient(dialogElement) {
        const cfg = config();
        const nameInput = document.getElementById('clientName');
        const uriInput = document.getElementById('clientURI');
        const lifetimeInput = document.getElementById('lifetime');
        if (window.jQuery && dialogElement) {
            window.jQuery(dialogElement).dialog('close');
        }
        try {
            const response = await carlosPage.send(cfg.addClientUrl, {
                name: nameInput ? nameInput.value : '',
                uri: uriInput ? uriInput.value : '',
                lifetime: lifetimeInput ? lifetimeInput.value : ''
            });
            const result = await response.json();
            if (result.success) {
                if (nameInput) {
                    nameInput.value = '';
                }
                if (uriInput) {
                    uriInput.value = '';
                }
                if (lifetimeInput) {
                    lifetimeInput.value = '';
                }
                await listClients();
            } else {
                window.alert(result.error);
            }
        } catch (_err) {
            window.alert('Failed to add client.');
        }
    }

    carlosPage.start('admin.apiClients', (root) => {
        root.querySelectorAll('[data-carlos-browser-origin]').forEach((cell) => {
            cell.textContent = window.location.origin + cell.textContent.trim();
        });

        listClients();
        listTokens();

        if (window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.dialog === 'function') {
            const cfg = root.dataset;
            const addLabel = cfg.addClientLabel || 'Add Client';
            const cancelLabel = cfg.cancelLabel || 'Cancel';
            const buttons = {};
            buttons[addLabel] = function () {
                addClient(this);
            };
            buttons[cancelLabel] = function () {
                window.jQuery(this).dialog('close');
            };
            window.jQuery('#new-form').dialog({
                autoOpen: false,
                height: 400,
                width: 450,
                modal: true,
                buttons: buttons,
                close: function () {
                }
            });
        }
    });

    carlosPage.on('click', {
        'admin.apiClients.openDialog': () => {
            if (window.jQuery && window.jQuery.fn && typeof window.jQuery.fn.dialog === 'function') {
                window.jQuery('#new-form').dialog('open');
            }
        },
        'admin.apiClients.deleteClient': (button) => {
            deleteClient(button.dataset.clientId);
        },
        'admin.apiClients.revokeToken': (button) => {
            revokeToken(button.dataset.tokenId);
        }
    });
}());
