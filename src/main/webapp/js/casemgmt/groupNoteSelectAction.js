/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function notifyOpenerAndClose() {
        try {
            const body = document.body;
            const noteId = body ? body.dataset.groupNoteId : '';
            const chartCount = body ? body.dataset.groupNoteCharts : '';
            // The chart window asks about these charts when its note is saved again.
            if (window.opener && typeof window.opener.groupNoteShared === 'function') {
                window.opener.groupNoteShared(noteId, chartCount);
            }
        } finally {
            window.close();
        }
    }

    if (document.readyState === 'complete') {
        notifyOpenerAndClose();
    } else {
        window.addEventListener('load', notifyOpenerAndClose);
    }
}());
