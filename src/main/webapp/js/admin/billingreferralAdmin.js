/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billingreferralAdmin.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function popupOscarRx(vheight, vwidth, varpage) {
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(varpage, 'ps_add', windowprops);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window;
            }
            popup.focus();
        }
    }

    function clearMe() {
        document.getElementById('nameQuery').value = '';
        document.getElementById('specialtyQuery').value = '';
        document.getElementById('showHidden').checked = false;
        document.getElementById('addressQuery').value = '';
    }

    carlosPage.on('click', {
        'admin.billingreferral.clear': clearMe,
        'admin.billingreferral.add': function (button, event) {
            event.preventDefault();
            if (button && button.dataset.url) {
                popupOscarRx(625, 1024, button.dataset.url);
            }
        }
    });
}());
