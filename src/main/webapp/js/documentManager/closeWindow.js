/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * SPDX-FileCopyrightText: 2001-2002 Department of Family Medicine, McMaster University
 * Modifications by CARLOS Contributors, 2026: externalized from closeWindow.html.
 */
(function () {
    'use strict';

    const openerWindow = window.opener;
    if (openerWindow && !openerWindow.closed) {
        try {
            if (openerWindow.location.origin === window.location.origin) {
                openerWindow.location.reload();
                openerWindow.focus();
            }
        } catch {
            // Cross-origin opener cannot be reloaded or focused.
        }
    }
    window.close();
}());
