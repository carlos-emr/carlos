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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function updateScratch() {
        carlosPage.tell('carlos:scratchpad-version-changed');
        const opener = carlosPage.opener();
        if (opener && typeof opener.scratchpadVersionChanged === 'function') {
            opener.scratchpadVersionChanged();
        }
    }

    async function deleteVersion(button) {
        const message = button.dataset.confirm || 'Are you sure you would like to delete this version?';
        if (!window.confirm(message)) {
            return;
        }
        button.disabled = true;
        const container = document.getElementById('scratchpad-version');
        try {
            const response = await carlosPage.send(button.dataset.deleteUrl, { id: button.dataset.versionId });
            const result = await response.json();
            const alertBox = document.createElement('div');
            alertBox.role = 'alert';
            if (result && result.success) {
                alertBox.className = 'alert alert-success';
                alertBox.textContent = 'Scratchpad version ' + result.version + ' deleted successfully.';
                container.replaceWith(alertBox);
            } else {
                alertBox.className = 'alert alert-danger';
                alertBox.textContent = 'Error deleting scratchpad version: ' + (result ? result.version : '');
                container.appendChild(alertBox);
                button.disabled = false;
            }
            updateScratch();
        } catch (error) {
            const detail = error && error.status === 401 ? 'signed out' : (error && error.status ? error.status : 'error');
            window.alert('Error deleting version: ' + detail + '. Please try again.');
            button.disabled = false;
        }
    }

    carlosPage.start('scratch.version', () => {
        window.addEventListener('beforeunload', updateScratch);
    });

    carlosPage.on('click', {
        'scratch.deleteVersion': (button) => deleteVersion(button)
    });
}());
