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
 * Modifications by CARLOS Contributors, 2026: derived from billingShortcutPg2.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function onSave() {
        const submitTypeString = document.forms[0].submitType.value;
        return confirm("Are you sure you want to " + submitTypeString + "?");
    }

    carlosPage.on('click', {
        'billing.shortcut.pg2.submitType': function (control) {
            if (document.forms[0] && document.forms[0].submitType) {
                document.forms[0].submitType.value = control.dataset.submitType || control.value || '';
            }
        }
    });

    carlosPage.on('submit', {
        'billing.shortcut.pg2.save': function (_control, event) {
            if (!onSave()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.start('billing.shortcut.pg2.saved', function () {
        window.close();
    });
}());
