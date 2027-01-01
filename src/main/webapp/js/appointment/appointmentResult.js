/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from appointment result JSPs.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function refreshOpener() {
        try {
            self.opener.refresh();
        } catch {
            // The opener may be closed or cross-origin.
        }
    }

    function refreshAndClose() {
        refreshOpener();
        self.close();
    }

    carlosPage.start('appointment.focusWindow', () => {
        window.focus();
    });

    carlosPage.start('appointment.markCopyPaste', () => {
        localStorage.setItem('copyPaste', '1');
    });

    carlosPage.start('appointment.addResult', (part) => {
        const waitingListForm = document.forms.namedItem('updateWLFrm');
        let removeFromWaitingList = false;
        if (waitingListForm) {
            const promptText = (waitingListForm.dataset.waitingListPrefix || '')
                + (waitingListForm.dataset.waitingListName || '');
            removeFromWaitingList = window.confirm(promptText);
        }
        const receiptUrl = part.dataset.receiptUrl;
        if (receiptUrl) {
            popupPage(350, 750, receiptUrl);
        }
        if (removeFromWaitingList) {
            // removeFromWaitingListResult.jsp reloads the opener and closes the popup after POST completes.
            waitingListForm.submit();
            return;
        }
        if (part.dataset.success === 'true') {
            refreshAndClose();
        }
    });

    carlosPage.start('appointment.updateResult', (part) => {
        const receiptUrl = part.dataset.receiptUrl;
        if (receiptUrl) {
            popupFocusPage(350, 750, receiptUrl, 'appointmentReceipt');
        }
    });

    carlosPage.start('appointment.addPrintResult', (part) => {
        refreshOpener();
        const daySheetUrl = part.dataset.daySheetUrl;
        if (daySheetUrl) {
            popupPage(350, 750, daySheetUrl);
        }
        self.close();
    });

    carlosPage.on('click', {
        'appointment.refreshAndClose': () => {
            refreshAndClose();
        }
    });
}());
