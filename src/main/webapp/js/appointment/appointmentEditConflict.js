/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentEditConflict.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('appointment.editConflict', () => {
        // Show the current appointment on the day sheet behind this popup; the popup stays open so the refusal is read.
        try {
            if (window.opener && typeof window.opener.refresh === 'function') {
                window.opener.refresh();
            }
        } catch {
            // The opener may be closed or cross-origin.
        }
    });

    carlosPage.on('click', {
        'appointment.closeOrBack': () => {
            if (window.opener) {
                window.close();
            } else {
                window.history.back();
            }
        }
    });
}());
