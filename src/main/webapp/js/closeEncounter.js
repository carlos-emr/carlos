/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// Wait for the linked scripts appended by response filters before closing the page.
window.addEventListener('load', function () {
    // ChartSpace owns the notes frame and the opener that needs refreshing.
    const encounterWindow = window.top || window;
    if (encounterWindow.opener) encounterWindow.opener.location.reload(true);
    encounterWindow.close();
}, {once: true});
