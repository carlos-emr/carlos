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
 * Modifications by CARLOS Contributors, 2026: derived from ManageBillingCodes.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function display(elements) {
        for (let idx = 0; idx < elements.length; ++idx) {
            elements[idx].style.display = 'block';
        }
    }

    function onPrint() {
        const checked = document.getElementsByName('printHP');
        for (let idx = 0; idx < checked.length; ++idx) {
            if (checked[idx].checked) {
                return true;
            }
        }
        window.alert('You should check at least one prevention by selecting a checkbox next to a prevention');
        return false;
    }

    carlosPage.on('click', {
        'billing.codes.enablePrint': function (button) {
            if (button.value === 'Enable Print') {
                button.value = 'Print';
                display(document.getElementsByName('printHP'));
                display(document.getElementsByName('printSp'));
            } else if (onPrint() && document.printFrm) {
                document.printFrm.submit();
            }
        }
    });
}());
