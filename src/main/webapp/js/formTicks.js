/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/*
 * Tells the server which tick boxes and radio groups a form page has shown (ShownTicks.java).
 *
 * A browser sends nothing for an empty tick box, and the server keeps the saved answer of everything that a page does not send.
 * Without this list a saved tick could never be taken away, neither from the record nor from the paper.
 *
 * The browser fires "formdata" each time it collects the answers of a form: for a button, for form.submit(), for a save and for a
 * print. The list is added there and is not a field of the page: the page check for unsaved changes (jquery.are-you-sure.js)
 * would take a new or changed field for a change by the user.
 */
(function () {
    'use strict';

    /** A disabled box is left out: the browser never sends it, so its absence says nothing. */
    function shownTicks(form) {
        const names = new Set();
        for (const control of form.elements) {
            if ((control.type === 'checkbox' || control.type === 'radio') && control.name && !control.matches(':disabled')) {
                names.add(control.name);
            }
        }
        return Array.from(names).join(',');
    }

    document.addEventListener('formdata', function (event) {
        event.formData.set('carlosShownTicks', shownTicks(event.target));
    });
})();
