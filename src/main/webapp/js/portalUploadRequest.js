/*
 * Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
 *
 * "Ask the patient to send something" box on the patient's record
 * (WEB-INF/jsp/demographic/portalUploadRequest.jsp).
 *
 * Loads what was asked before and posts a new request to PortalUploadRequest2Action. Every POST
 * carries the CSRF-TOKEN header. Everything the server returns, the staff member's own words
 * included, is written with textContent; nothing is ever inserted as markup.
 */
(function () {
    'use strict';
    const CSRF_WAIT_MS = 15000;
    const REQUEST_TIMEOUT_MS = 30000;

    document.querySelectorAll('[data-portal-upload]').forEach(function (root) {
        const part = role => root.querySelector('[data-role="' + role + '"]');
        const message = key => {
            const node = root.querySelector('[data-message="' + key + '"]');
            return node ? node.textContent : key;
        };
        const dialog = part('dialog');
        const open = part('open');
        const summary = part('summary');
        const status = part('status');
        const create = part('create');
        const send = part('send');
        const rows = part('requests');
        let busy = false;

        async function csrfToken() {
            // csrf-token.jspf publishes its token fetch as window.csrfTokenReady. It may reject,
            // and a form on the page may already carry the token.
            let timer;
            try {
                if (window.csrfTokenReady) {
                    await Promise.race([window.csrfTokenReady, new Promise((_, reject) => {
                        timer = setTimeout(() => reject(new Error('csrf wait timed out')), CSRF_WAIT_MS);
                    })]);
                }
            } catch (_) { /* re-checked below */ } finally { clearTimeout(timer); }
            const input = Array.from(document.querySelectorAll('input[name="CSRF-TOKEN"]')).find(field => field.value);
            if (!input) {
                throw new Error('csrf unavailable');
            }
            return input.value;
        }

        /** Resolves with {status, body}; body is null when the answer is not JSON. */
        async function post(values) {
            const token = await csrfToken();
            const controller = new AbortController();
            const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
            try {
                const response = await fetch(root.dataset.endpoint, {
                    method: 'POST', credentials: 'same-origin', cache: 'no-store',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded',
                        'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': token },
                    body: new URLSearchParams(Object.assign({ demographicNo: root.dataset.patient }, values)),
                    signal: controller.signal
                });
                let body = null;
                try { body = await response.json(); } catch (_) { /* an error page, not JSON */ }
                return { status: response.status, body: body };
            } finally {
                clearTimeout(timer);
            }
        }

        function day(seconds) {
            return new Date(seconds * 1000).toLocaleDateString();
        }

        function cell(row, text) {
            const td = document.createElement('td');
            td.textContent = text;
            row.appendChild(td);
            return td;
        }

        function show(state) {
            const list = state.requests || [];
            rows.replaceChildren();
            list.forEach(function (item) {
                const row = document.createElement('tr');
                const asked = cell(row, item.need);
                const why = document.createElement('div');
                why.className = 'portal-booking-muted';
                why.textContent = item.why;
                asked.appendChild(why);
                cell(row, message('state.' + item.state));
                cell(row, day(item.createdAt));
                cell(row, day(item.expiresAt));
                rows.appendChild(row);
            });
            const openCount = list.filter(item => item.state === 'open').length;
            if (!state.enabled) {
                summary.textContent = message('off');
            } else if (list.length === 0) {
                summary.textContent = message('empty');
            } else {
                summary.textContent = message('openCount').replace('{count}', String(openCount));
            }
            open.hidden = !state.enabled && list.length === 0;
            if (create) {
                create.hidden = !state.mayCreate;
            }
        }

        async function load() {
            try {
                const answer = await post({ method: 'panel' });
                if (answer.status !== 200 || !answer.body || !answer.body.ok) {
                    throw new Error('panel unavailable');
                }
                show(answer.body);
            } catch (_) {
                summary.textContent = message('unavailable');
                open.hidden = true;
            }
        }

        /**
         * Why nothing was sent, in the page's language. The action names the reason; a reason
         * about the provider's name or about the text has one shared sentence. A reason this
         * page has no sentence for falls back to the action's own (English) one.
         */
        function refusal(body) {
            const reason = /^[a-z0-9_]{1,64}$/.test(body.reason) ? body.reason : '';
            const keys = ['refusal.' + reason];
            if ((reason.startsWith('provider_') && reason !== 'provider_limit') || reason === 'bad_provider') {
                keys.push('refusal.name');
            } else if (reason.startsWith('need_') || reason.startsWith('why_')) {
                keys.push('refusal.text');
            }
            for (const key of keys) {
                if (root.querySelector('[data-message="' + key + '"]')) {
                    return message(key);
                }
            }
            return typeof body.message === 'string' ? body.message : message('refusal.other');
        }

        function chosen(name) {
            const picked = root.querySelector('input[name="' + name + '"]:checked');
            return picked ? picked.value : '';
        }

        async function ask() {
            if (busy) {
                return;
            }
            const need = part('need').value.trim();
            const why = part('why').value.trim();
            if (!need || !why) {
                status.textContent = message('fill');
                return;
            }
            busy = true;
            send.disabled = true;
            status.textContent = message('sending');
            try {
                const answer = await post({ method: 'create', need: need, why: why,
                    maxFiles: chosen('portalUploadFiles'), days: chosen('portalUploadDays') });
                if (answer.status === 201 && answer.body && answer.body.ok) {
                    part('need').value = '';
                    part('why').value = '';
                    status.textContent = message('sent');
                } else if (answer.body && typeof answer.body.reason === 'string') {
                    status.textContent = refusal(answer.body);
                } else {
                    status.textContent = message('failed');
                }
            } catch (_) {
                status.textContent = message('failed');
            } finally {
                busy = false;
                send.disabled = false;
            }
            await load();
        }

        open.addEventListener('click', function () {
            status.textContent = '';
            if (typeof dialog.showModal === 'function') {
                dialog.showModal();
            } else {
                dialog.setAttribute('open', '');
            }
        });
        root.querySelectorAll('[data-role="close"]').forEach(function (button) {
            button.addEventListener('click', function () {
                if (typeof dialog.close === 'function') {
                    dialog.close();
                } else {
                    dialog.removeAttribute('open');
                }
            });
        });
        if (send) {
            send.addEventListener('click', ask);
        }
        load();
    });
}());
