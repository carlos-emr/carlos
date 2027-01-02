/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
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
 */
(function () {
    'use strict';

    let updateFormUrl = '';
    let popupWindowName = '';

    function openPopup(height, width, top, left, url, windowName) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top='
            + top + ',left=' + left;
        const opened = window.open(url, windowName, windowProps);
        if (opened) {
            if (!opened.opener) {
                opened.opener = window.self;
            }
            opened.focus();
        }
        return false;
    }

    carlosPage.start('rx.displayRecord', (root) => {
        updateFormUrl = root.dataset.updateFormUrl || '';
        popupWindowName = root.dataset.windowName || '';
    });

    // Called by js/rx/recordDetails.js when #rxUpdateFormBtn is clicked.
    window.updateForm = function () {
        if (!updateFormUrl) {
            return false;
        }
        return openPopup(250, 500, 0, 0, updateFormUrl, popupWindowName);
    };
}());
