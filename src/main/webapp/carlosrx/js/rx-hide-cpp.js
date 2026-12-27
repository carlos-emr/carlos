/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/*
 * The medication profile's "Hide from CPP" checkboxes (ListDrugs.jsp, loaded into SearchDrug3.jsp).
 *
 * Each change posts carlosrx/hideCpp, which answers "ok" once the flag is stored. The checkbox used to
 * fire the request and forget it, so a refused or failed save left it showing a state the
 * database did not have, with no message (#5001). Now the box is held while the save is in
 * flight; anything but a completed "ok" puts it back to the stored state and tells the user.
 */
var RxHideCpp = (function () {
    'use strict';
    const pending = new Set();

    /**
     * Saves one checkbox's new state.
     *
     * @param {Object} options
     * @param {HTMLInputElement} options.checkbox the changed checkbox (already showing the new state)
     * @param {string} options.url the carlosrx/hideCpp URL
     * @param {string|number} options.prescriptId the drug id
     * @param {string} options.csrfToken the page's CSRF token
     * @param {string} options.failureMessage shown when the change was not stored
     * @param {Function} options.fetch window.fetch
     * @param {Function} options.alert window.alert
     * @param {Function} [options.reload] re-renders the list from the stored flags; called after any
     *     failure, because a lost or unreadable answer can follow a save that did commit
     * @return {Promise<boolean>} whether the change was stored
     */
    function save(options) {
        var checkbox = options.checkbox;
        var requested = checkbox.checked;
        pending.add(options.prescriptId);
        checkbox.disabled = true;
        var body = 'method=update&prescriptId=' + encodeURIComponent(options.prescriptId)
            + '&value=' + encodeURIComponent(requested);
        return Promise.resolve().then(function () {
            return options.fetch(options.url, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': options.csrfToken
                },
                credentials: 'same-origin',
                body: body
            });
        }).then(function (response) {
            // A redirect (expired session, login page) or an error page is not a stored change.
            if (!response?.ok || response.redirected) throw new Error('refused');
            return response.text();
        }).then(function (text) {
            if (String(text).trim() !== 'ok') throw new Error('unexpected response');
        }).then(function () {
            pending.delete(options.prescriptId);
            checkbox.checked = requested;
            checkbox.disabled = false;
            // A different view may have read the previous flag before the write committed.
            if (!checkbox.isConnected || checkbox.closest('#drugProfile[aria-busy="true"]')) {
                options.reload?.();
            }
            return true;
        }, function () {
            // The likely stored state until the list is re-read: a refusal (403, 4xx) wrote nothing,
            // but a network failure or an unreadable answer may follow a save that did commit, so
            // the list is reloaded from the database rather than trusted to this guess.
            pending.delete(options.prescriptId);
            checkbox.checked = !requested;
            checkbox.disabled = false;
            options.alert(options.failureMessage);
            if (typeof options.reload === 'function') options.reload();
            return false;
        });
    }

    return {save: save, isPending: id => pending.has(id)};
}());
if (typeof module !== 'undefined' && module.exports) module.exports = RxHideCpp;
