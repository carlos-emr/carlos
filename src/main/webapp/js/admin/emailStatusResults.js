/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from emailStatusResults.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // manageEmails.jsp appends this fragment on every search; bind the document listener once.
    if (window.carlosEmailStatusResultsBound) {
        return;
    }
    window.carlosEmailStatusResultsBound = true;

    document.addEventListener('click', function (event) {
        const resolveButton = event.target.closest('.btnResolve[data-email-log-id]');
        if (resolveButton) {
            if (typeof window.resolve === 'function') {
                window.resolve(resolveButton.dataset.emailLogId);
            }
            return;
        }
        const resendButton = event.target.closest('.btnResend[data-email-log-id]');
        if (resendButton && typeof window.resend === 'function') {
            window.resend(resendButton.dataset.emailLogId);
        }
    });
}());
