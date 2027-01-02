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
 * Modifications by CARLOS Contributors, 2026: derived from encounter/oscarMeasurements group JSPs.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('measurements.resizePopup', (element) => {
        const width = Number(element.dataset.width) || 1000;
        const height = Number(element.dataset.height) || 500;
        window.resizeTo(width, height);
    });

    carlosPage.on('submit', {
        'measurements.defineGroup.validate': (form, event) => {
            const nameField = form.elements.groupName;
            const value = nameField ? nameField.value : '';
            if (!value) {
                event.preventDefault();
                window.alert(form.dataset.emptyMessage || '');
            }
        }
    });

    carlosPage.on('click', {
        'measurements.group.confirmDelete': (button, event) => {
            const select = document.getElementById('selectedGroupName');
            const selected = select ? select.value : '';
            const prefix = button.dataset.confirmPrefix || '';
            const suffix = button.dataset.confirmSuffix || '';
            if (!selected || !window.confirm(prefix + selected + suffix)) {
                event.preventDefault();
            }
        }
    });
}());
