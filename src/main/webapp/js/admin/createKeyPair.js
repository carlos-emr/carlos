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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modified by the CARLOS EMR Project (2026+): moved out of admin/keygen/createKey.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/** Administration, Key Pair Creation: the field for another lab type, and one request for each form. */
(function () {
    'use strict';

    const OTHER = 'OTHER';

    carlosPage.on('change', {
        'admin.chooseLabType': (select) => {
            document.getElementById(OTHER).style.visibility = select.value === OTHER ? 'visible' : 'hidden';
        }
    });

    carlosPage.on('submit', {
        'admin.createKeyPair': (form, event) => {
            const {name, type, otherType} = form.elements;
            const missing = name.value === '' && form.dataset.noName
                || type.value === OTHER && otherType.value === '' && form.dataset.noType;
            if (missing) {
                event.preventDefault();
                alert(missing);
                return;
            }
            document.getElementById('success').style.display = 'block';
            document.getElementById('fail').style.display = 'none';
            // The browser saves the file and keeps this page. A second click could make it drop the file.
            form.querySelector('input[type=submit]').disabled = true;
            document.getElementById('nextKey').hidden = false;
        }
    });
}());
