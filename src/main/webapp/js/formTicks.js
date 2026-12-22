/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/*
 * Tells the server which tick boxes a form page has shown (ShownTicks.java).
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

    /**
     * Two kinds of controls are left out, because their absence does not say that somebody took an answer away. A disabled box is
     * never sent. A radio button cannot be unticked in a browser: when a question with a saved answer has none selected, the page
     * did not show the answer. The Edinburgh scale is filled in by a script, which may not have run yet.
     */
    function shownTicks(form) {
        const names = new Set();
        for (const control of form.elements) {
            if (control.type === 'checkbox' && control.name && !control.matches(':disabled')) names.add(control.name);
        }
        return Array.from(names).join(',');
    }

    document.addEventListener('formdata', function (event) {
        event.formData.set('carlosShownTicks', shownTicks(event.target));
    });
})();
