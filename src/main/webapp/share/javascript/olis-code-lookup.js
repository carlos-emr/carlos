/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/**
 * OLIS search page: finds test codes that the two code filters do not list. Ontario Health publishes
 * about 3,500 request codes and 50,000 result codes, and a list on the page holds only the first of them.
 * A field with data-code-table fills the list named by data-code-list as the user types.
 */
(function (window, document) {
    'use strict';

    var DELAY_MS = 300;
    var MIN_LENGTH = 2;

    function connect(field, app) {
        var list = document.getElementById(field.getAttribute('data-code-list'));
        var note = document.getElementById(field.getAttribute('aria-describedby'));
        var firstCodes = Array.prototype.map.call(list.options, function (option) {
            return { code: option.value, label: option.text };
        });
        var firstNote = note.textContent;
        var timer = null;
        var lastRequest = 0;

        /** Codes that are chosen stay in the list, in front, whatever the user looks up next. */
        function show(codes, message) {
            var chosen = Array.prototype.filter.call(list.options, function (option) {
                return option.selected;
            });
            var chosenCodes = chosen.map(function (option) {
                return option.value;
            });
            var others = codes.filter(function (entry) {
                return chosenCodes.indexOf(entry.code) < 0;
            }).map(function (entry) {
                var option = document.createElement('option');
                option.value = entry.code;
                option.textContent = entry.label;
                return option;
            });
            list.replaceChildren.apply(list, chosen.concat(others));
            note.textContent = message;
        }

        function lookUp() {
            window.clearTimeout(timer);
            // An answer that arrives after the next one was asked for is out of date.
            var request = ++lastRequest;
            var query = field.value.trim();
            if (query.length < MIN_LENGTH) {
                show(firstCodes, firstNote);
                return;
            }
            window.fetch(app.getAttribute('data-codes-url') + '?table=' + field.getAttribute('data-code-table')
                    + '&query=' + encodeURIComponent(query), {
                credentials: 'same-origin',
                headers: { 'X-Requested-With': 'XMLHttpRequest' }
            }).then(function (response) {
                if (!response.ok) {
                    throw new Error('HTTP ' + response.status);
                }
                return response.json();
            }).then(function (answer) {
                if (request !== lastRequest) {
                    return;
                }
                var message = answer.shortened ? app.getAttribute('data-codes-shortened') : '';
                show(answer.codes.map(function (entry) {
                    return { code: entry.code, label: entry.code + ' - ' + entry.name };
                }), answer.codes.length ? message : app.getAttribute('data-codes-none'));
            }).catch(function () {
                if (request === lastRequest) {
                    note.textContent = app.getAttribute('data-codes-failed');
                }
            });
        }

        field.addEventListener('input', function () {
            window.clearTimeout(timer);
            timer = window.setTimeout(lookUp, DELAY_MS);
        });
        field.addEventListener('keydown', function (event) {
            if (event.key === 'Enter') {
                // Enter here means "find the code", not "send the search to OLIS".
                event.preventDefault();
                lookUp();
            }
        });
        // The browser empties the field and the choices right after this event.
        field.form.addEventListener('reset', function () {
            window.setTimeout(lookUp, 0);
        });
    }

    function init() {
        var app = document.getElementById('olisSearchApp');
        if (app) {
            document.querySelectorAll('[data-code-table]').forEach(function (field) {
                connect(field, app);
            });
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
}(window, document));
