/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/*
 * Keeps a reference to the jQuery CARLOS loads for its eForm chrome, the copy that carries jQuery UI.
 *
 * The eForm pages load jQuery 3.7.1, jquery-compat.js and jQuery UI in <head>, then this file, then
 * the form's own scripts. An OSCAR-era form that loads its own jQuery (the OSCAR 19 Rourke Baby
 * Record loads ../js/jquery-1.9.1.min.js, aliased to the legacy jQuery+compat bundle) replaces
 * window.jQuery with a second copy that has no jQuery UI, and its jQuery.noConflict() restores only $.
 * The floating toolbar runs after the form, so without this reference its Attach button would call
 * .dialog() on the form's copy and fail.
 *
 * The first value wins: nothing the form runs later can replace it.
 */
(function () {
    if (window.__carlosEformJQuery || typeof window.jQuery !== "function") {
        return;
    }
    Object.defineProperty(window, "__carlosEformJQuery", {
        value: window.jQuery,
        writable: false,
        configurable: false,
        enumerable: false
    });
})();
