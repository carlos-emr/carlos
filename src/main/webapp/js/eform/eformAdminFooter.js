/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    /**
     * Resolves the CSRF token seeded by csrf-token.jspf, retrying via fetchCsrfToken
     * when the bootstrap promise failed or was absent (AJAX fragment load).
     *
     * @param {string} contextPath servlet context path
     * @returns {Promise<string|null>} resolved token or null
     */
    async function carlosEformCsrfToken(contextPath) {
        const bootstrapPromise = window.csrfTokenReady;
        try {
            if (bootstrapPromise) {
                await bootstrapPromise;
            }
        } catch (err) {
            // Bootstrap fetch failed; fall through to retry below.
        }
        let csrf = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrf && csrf.value) {
            return csrf.value;
        }
        const attempts = bootstrapPromise ? 1 : 2;
        for (let attempt = 0; attempt < attempts; attempt++) {
            try {
                if (typeof window.fetchCsrfToken === 'function') {
                    await window.fetchCsrfToken(contextPath);
                }
            } catch (err) {
                // Retry once more when running as a fragment without bootstrap.
            }
            csrf = document.querySelector('input[name="CSRF-TOKEN"]');
            if (csrf && csrf.value) {
                return csrf.value;
            }
        }
        return null;
    }

    /**
     * Builds and submits a hidden POST form with a fresh CSRF token.
     *
     * @param {string} actionUrl target POST URL
     * @param {Record<string, string>} fields form field name/value pairs
     * @param {string} contextPath servlet context path
     * @param {string} unavailableMessage alert text when token cannot be obtained
     * @returns {Promise<boolean>} true if submitted
     */
    async function carlosEformPostAction(actionUrl, fields, contextPath, unavailableMessage) {
        const token = await carlosEformCsrfToken(contextPath);
        if (!token) {
            window.alert(unavailableMessage);
            return false;
        }
        const form = document.createElement('form');
        form.method = 'post';
        form.action = actionUrl;
        for (const [name, value] of Object.entries(fields)) {
            const input = document.createElement('input');
            input.type = 'hidden';
            input.name = name;
            input.value = value;
            form.appendChild(input);
        }
        const tokenInput = document.createElement('input');
        tokenInput.type = 'hidden';
        tokenInput.name = 'CSRF-TOKEN';
        tokenInput.value = token;
        form.appendChild(tokenInput);
        document.body.appendChild(form);
        form.submit();
        return true;
    }

    window.carlosEformCsrfToken = carlosEformCsrfToken;
    window.carlosEformPostAction = carlosEformPostAction;

    /**
     * Renders confirmation modal text safely using DOM nodes rather than raw HTML.
     */
    function populateConfirmModalBody(body, anchor) {
        body.textContent = '';
        if (anchor.dataset.confirmIcon === 'warning') {
            const icon = document.createElement('i');
            icon.className = 'fa-solid fa-triangle-exclamation fa-lg';
            body.appendChild(icon);
            body.appendChild(document.createTextNode(' '));
        }
        const prefix = anchor.dataset.confirmMessage || anchor.getAttribute('data-confirm') || '';
        body.appendChild(document.createTextNode(prefix));
        if (anchor.dataset.confirmSubject) {
            const strong = document.createElement('strong');
            strong.textContent = anchor.dataset.confirmSubject;
            body.appendChild(strong);
        }
        if (anchor.dataset.confirmSuffix) {
            body.appendChild(document.createTextNode(anchor.dataset.confirmSuffix));
        }
    }

    function initAdminFooter() {
        if (window.confirmModalInitialized) {
            return;
        }
        window.confirmModalInitialized = true;

        let pendingConfirmForm = null;
        const confirmedButton = () => document.getElementById('dataConfirmed');

        document.addEventListener('click', (event) => {
            const confirmLink = event.target.closest('a[data-confirm], a[data-confirm-message]');
            if (confirmLink) {
                event.preventDefault();
                const body = document.getElementById('confirmModalBody');
                const confirmBtn = confirmedButton();
                const modalEl = document.getElementById('confirmModal');
                if (!body || !confirmBtn || !modalEl || !window.bootstrap) {
                    return;
                }
                populateConfirmModalBody(body, confirmLink);
                const parentForm = confirmLink.closest('form');
                if (parentForm && (parentForm.getAttribute('method') || '').toLowerCase() === 'post') {
                    confirmBtn.removeAttribute('href');
                    pendingConfirmForm = parentForm;
                } else {
                    const href = confirmLink.getAttribute('href');
                    if (href) {
                        confirmBtn.setAttribute('href', href);
                    }
                    pendingConfirmForm = null;
                }
                window.bootstrap.Modal.getOrCreateInstance(modalEl).show();
                return;
            }

            const confirmBtn = event.target.closest('#dataConfirmed');
            if (confirmBtn) {
                event.stopPropagation();
                const modalEl = document.getElementById('confirmModal');
                if (pendingConfirmForm) {
                    const formEl = pendingConfirmForm;
                    pendingConfirmForm = null;
                    if (typeof window.carlosSubmitForm === 'function') {
                        const originalSubmit = formEl.submit;
                        formEl.submit = function () {
                            delete formEl.submit;
                            window.carlosSubmitForm(formEl);
                        };
                        try {
                            if (window.jQuery) {
                                window.jQuery(formEl).trigger('submit');
                            } else {
                                formEl.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true}));
                            }
                        } finally {
                            if (originalSubmit !== HTMLFormElement.prototype.submit) {
                                formEl.submit = originalSubmit;
                            } else {
                                delete formEl.submit;
                            }
                        }
                    } else {
                        window.alert('This page did not finish loading. Please reload it and try again.');
                    }
                }
                if (modalEl && window.bootstrap) {
                    window.bootstrap.Modal.getOrCreateInstance(modalEl).hide();
                }
                return;
            }

            const visualLink = event.target.closest('#dynamic-content a.eformVisualEditorLink');
            if (visualLink) {
                const href = visualLink.getAttribute('href');
                if (href && typeof window.carlosOpenInAdminFrame === 'function') {
                    event.preventDefault();
                    window.carlosOpenInAdminFrame(href, visualLink.getAttribute('title'));
                }
                return;
            }

            const contentLink = event.target.closest('#dynamic-content a.contentLink:not(#dataConfirmed)');
            if (contentLink && window.jQuery) {
                const href = contentLink.getAttribute('href');
                event.preventDefault();
                if (!href || href === '#' || href.trimStart().toLowerCase().startsWith('java' + 'script:')) {
                    return;
                }
                window.jQuery('#dynamic-content').load(href, (response, status, xhr) => {
                    if (status === 'error') {
                        const target = document.getElementById('dynamic-content');
                        if (target) {
                            target.textContent = 'Sorry but there was an error: ' + xhr.status + ' ' + xhr.statusText;
                        }
                    }
                    if (window.bootstrap) {
                        document.querySelectorAll('#dynamic-content .dropdown-toggle').forEach((el) => {
                            new window.bootstrap.Dropdown(el);
                        });
                    }
                });
            }
        });
    }

    initAdminFooter();
}());
