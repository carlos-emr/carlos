/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/refreshScheduleAndClose.jspf.
 */
(function () {
    'use strict';

    function refreshAndClose() {
        try {
            self.opener.refresh();
        } catch {
            // The opener may be closed or cross-origin.
        }
        self.close();
    }

    const domReady = document.readyState === 'complete'
        || performance.getEntriesByType?.('navigation')[0]?.domContentLoadedEventStart > 0;
    if (domReady) {
        refreshAndClose();
    } else {
        document.addEventListener('DOMContentLoaded', refreshAndClose, {once: true});
    }
}());
