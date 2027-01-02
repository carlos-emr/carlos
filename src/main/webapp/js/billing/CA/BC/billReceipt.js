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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: extracted from billReceipt.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function popupPage(vheight, vwidth, varpage) {
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=no,menubars=no,toolbars=no,resizable=no';
        const popup = window.open(String(varpage), 'mywindow', windowprops);
        if (popup !== null && popup.opener === null) {
            popup.opener = window.self;
        }
    }

    function printInvoice(printStyle) {
        const intervalId = window.setInterval(function () {
            let ready = false;
            try {
                ready = Boolean(printStyle.sheet && printStyle.sheet.cssRules && printStyle.sheet.cssRules.length);
            } catch (_err) {
                ready = false;
            }
            if (ready) {
                window.clearInterval(intervalId);
                window.clearTimeout(timeoutId);
                window.print();
            }
        }, 500);
        const timeoutId = window.setTimeout(function () {
            window.clearInterval(intervalId);
            window.clearTimeout(timeoutId);
            window.alert('Something went wrong trying to print, please reload the page and try again');
        }, 10000);
    }

    function switchPrintStyle(withNotes) {
        const plainStyle = document.getElementById('printStyle');
        const notesStyle = document.getElementById('printStyleWithNotes');
        if (!plainStyle || !notesStyle) {
            return;
        }
        const activeStyle = withNotes ? notesStyle : plainStyle;
        const inactiveStyle = withNotes ? plainStyle : notesStyle;
        inactiveStyle.media = 'not all';
        inactiveStyle.disabled = true;
        activeStyle.media = 'print';
        activeStyle.disabled = false;
        printInvoice(activeStyle);
    }

    carlosPage.on('click', {
        'billing.bc.receipt.editInvoice': function (button) {
            if (button.dataset.editUrl) {
                popupPage(700, 750, button.dataset.editUrl);
            }
        },
        'billing.bc.receipt.printWithoutNotes': function () {
            switchPrintStyle(false);
        },
        'billing.bc.receipt.printWithNotes': function () {
            switchPrintStyle(true);
        }
    });
}());
