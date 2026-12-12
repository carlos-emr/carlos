/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// In ChartSpace's notes frame (#4349) the encounter window is the page holding the frame, so it is
// the one whose opener is refreshed and which closes; otherwise it is this window, as before.
var encounterWindow = window.top !== window ? window.top : window;
// Check if the parent window (window.opener) is available
if (encounterWindow.opener) {
    // Reload the parent window to ensure it reflects the latest changes
    encounterWindow.opener.location.reload(true);
}
encounterWindow.close();
