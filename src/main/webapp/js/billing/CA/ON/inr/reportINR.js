/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/inr/reportINR.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function jumpMenu(targ, selObj, restore) {
        var targets = { 'parent': window.parent, 'self': window, 'top': window.top };
        var targetWindow = Object.prototype.hasOwnProperty.call(targets, targ) ? targets[targ] : null;
        var dest = selObj && selObj.options && selObj.selectedIndex >= 0
            ? selObj.options[selObj.selectedIndex].value : '';
        if (targetWindow && dest && dest !== '#' && dest.charAt(0) === '/' && dest.charAt(1) !== '/') {
            targetWindow.location.assign(dest);
        }
        if (restore && selObj) selObj.selectedIndex = 0;
    }

    carlosPage.on('change', {
        'billing.inrReport.providerChange': function (select) {
            jumpMenu('parent', select, 0);
        }
    });
}());
