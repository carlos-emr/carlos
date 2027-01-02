/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    function saveSelection(form) {
        const chosen = function (listName) {
            const select = form.elements[listName];
            return select ? Array.from(select.selectedOptions, function (option) {
                return option.value;
            }).join(',') : '';
        };
        // The next panel selects the same forms again.
        if (form.elements.savedAddSelection) {
            form.elements.savedAddSelection.value = chosen('selectedAddTypes');
        }
        if (form.elements.savedDeleteSelection) {
            form.elements.savedDeleteSelection.value = chosen('selectedDeleteTypes');
        }
    }

    carlosPage.start('form.select', function (element) {
        const form = element.tagName === 'FORM' ? element : document.getElementById('selectForm');
        const panel = document.getElementById('dynamic-content');
        if (!form || !panel || !panel.contains(form)) {
            return;
        }
        function clearFailureAlerts() {
            if (!form.parentNode) {
                return;
            }
            form.parentNode.querySelectorAll('.carlos-admin-request-failed').forEach(function (alertEl) {
                alertEl.remove();
            });
        }
        form.addEventListener('submit', function (event) {
            event.preventDefault();
            saveSelection(form);
            clearFailureAlerts();
            const target = event.submitter && event.submitter.getAttribute('formaction')
                ? event.submitter.formAction
                : form.action;
            const csrfFromHelper = window.CarlosCsrf && typeof window.CarlosCsrf.token === 'function'
                ? window.CarlosCsrf.token()
                : '';
            const csrfEl = form.querySelector('input[name="CSRF-TOKEN"]')
                || document.querySelector('input[name="CSRF-TOKEN"]');
            const csrfToken = csrfFromHelper || (csrfEl ? csrfEl.value : '');
            const headers = {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest'
            };
            if (csrfToken) {
                headers['CSRF-TOKEN'] = csrfToken;
            }
            fetch(target, {
                method: 'POST',
                credentials: 'same-origin',
                headers: headers,
                body: new URLSearchParams(new FormData(form)).toString()
            }).then(function (response) {
                if (!response.ok) {
                    const err = new Error('Request failed: ' + response.status);
                    err.status = response.status;
                    throw err;
                }
                return response.text();
            }).then(function (html) {
                carlosPage.insert(panel, html);
            }).catch(function (err) {
                clearFailureAlerts();
                const notice = document.createElement('div');
                notice.className = 'alert alert-danger carlos-admin-request-failed';
                notice.setAttribute('role', 'alert');
                const message = window.carlosAdminRequestFailedMessage || 'Request failed.';
                notice.textContent = err && err.status ? 'HTTP ' + err.status + ': ' + message : message;
                form.before(notice);
            });
        });
    });

    carlosPage.on('click', {
        'form.select.save': function (button) {
            if (button.form) {
                saveSelection(button.form);
            }
        }
    });
}());
