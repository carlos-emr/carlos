/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
(function () {
    'use strict';
    const panel = document.getElementById('mycarlos-devices');
    if (!panel) return;
    const labels = new Map(Array.from(panel.querySelectorAll('[data-key]'), node => [node.dataset.key, node.textContent]));
    const list = document.getElementById('mycarlos-devices-list');
    const status = document.getElementById('mycarlos-devices-status');
    const check = document.getElementById('mycarlos-devices-check');
    let busy = false;
    function text(key) { return labels.get(key) || labels.get('error.changed'); }
    function element(tag, content) {
        const node = document.createElement(tag);
        if (content !== undefined) node.textContent = content;
        return node;
    }
    async function request(method, fields) {
        const params = new URLSearchParams({demographicNo: panel.dataset.patient, ...fields});
        const headers = {'Accept': 'application/json'};
        const options = {method, credentials: 'same-origin', redirect: 'error', cache: 'no-store', headers};
        let target = panel.dataset.endpoint;
        if (method === 'GET') target += '?' + params.toString();
        else {
            if (window.csrfTokenReady) await window.csrfTokenReady;
            const token = document.querySelector('input[name="CSRF-TOKEN"]');
            if (!token || !token.value) throw new Error('token unavailable');
            headers['CSRF-TOKEN'] = token.value;
            headers['X-Requested-With'] = 'XMLHttpRequest';
            options.body = params;
        }
        const response = await fetch(target, options);
        const payload = await response.json();
        if (!response.ok || payload.ok !== true) {
            const failure = new Error('approval request unconfirmed');
            failure.reason = payload && payload.reason;
            throw failure;
        }
        return payload;
    }
    // Removing a device: staff say how they checked the request came from the patient, and confirm it. The same form
    // asks the portal again when an earlier removal is not yet confirmed there.
    function removalForm(device, again) {
        const form = element('form');
        form.className = 'mycarlos-device-removal-form';
        form.method = 'post';
        form.action = panel.dataset.endpoint;
        if (!again) form.append(element('p', text('remove.body')));
        const label = element('label', text('remove.identity'));
        const select = element('select');
        select.required = true;
        select.append(element('option', ''));
        select.firstChild.value = '';
        ['in_person', 'chart_phone_callback'].forEach(check => {
            const option = element('option', text('remove.identity.' + check));
            option.value = check;
            select.append(option);
        });
        label.append(select);
        const confirmation = element('label');
        const confirmed = element('input');
        confirmed.type = 'checkbox';
        confirmed.required = true;
        confirmation.append(confirmed, document.createTextNode(text('remove.confirm')));
        const submit = element('button', text(again ? 'remove.retry' : 'remove.action'));
        submit.type = 'submit';
        submit.className = 'portal-button';
        form.append(label, confirmation, submit);
        form.addEventListener('submit', event => {
            event.preventDefault();
            if (!form.reportValidity()) return;
            run('remove', {deviceKeyId: device.deviceKeyId, identityCheck: select.value, confirmed: String(confirmed.checked)});
        });
        return form;
    }
    function render(state) {
        if (!Array.isArray(state.pending) || !Array.isArray(state.devices)) throw new Error('invalid approval state');
        list.replaceChildren();
        // The patient's "stop sending" comes first: approving a device does not lift it.
        const sending = state.sending;
        if (sending && typeof sending.at === 'string') {
            const key = !sending.stopped ? 'sending.resumed' : sending.by === 'device' ? 'sending.stoppedApp' : 'sending.stoppedPortal';
            const line = element('p', text(key).replace('{0}', sending.at));
            if (sending.stopped) line.className = 'delivery-warning';
            list.append(line);
        }
        // A clinic-wide fact (too many wrong codes today, or the code limit setting is invalid): emailed
        // codes approve nobody until it clears, so new devices wait here for staff.
        if (state.clinicCodesPaused === true) {
            const notice = element('p', text('codes.paused'));
            notice.className = 'mycarlos-devices-notice';
            notice.setAttribute('role', 'note');
            list.append(notice);
        }
        if (!state.pending.length && !state.devices.length) list.append(element('p', text('none')));
        state.devices.forEach(device => {
            const entry = element('div');
            entry.append(element('strong', text(device.removedAt ? 'status.removed' : 'status.accepted')));
            entry.append(element('pre', device.fingerprint));
            const unconfirmed = device.removedAt && device.removalConfirmed !== true;
            if (unconfirmed) entry.append(element('p', text('status.removalUnconfirmed')));
            if ((!device.removedAt || unconfirmed) && panel.dataset.write === 'true') {
                entry.append(removalForm(device, unconfirmed));
            }
            list.append(entry);
        });
        // A request staff can still approve comes first, with its form; expired ones follow it.
        const rows = state.pending.filter(row => !row.expired).concat(state.pending.filter(row => row.expired));
        rows.forEach(row => {
            const entry = element('div');
            entry.append(element('p', text(row.expired ? 'status.expired' : row.firstDevice ? 'first.body' : 'later.hint')));
            entry.append(element('pre', row.fingerprint));
            if (row.firstDevice && !row.expired && panel.dataset.write === 'true') {
                const form = element('form');
                form.className = 'mycarlos-device-approval-form';
                form.method = 'post';
                form.action = panel.dataset.endpoint;
                const label = element('label', text('device.fingerprint'));
                label.className = 'mycarlos-device-fingerprint';
                const input = element('input');
                input.type = 'text';
                input.required = true;
                input.minLength = input.maxLength = 64;
                input.pattern = '[0-9a-f]{64}';
                input.autocomplete = 'off';
                input.spellcheck = false;
                label.append(input);
                const confirmation = element('label');
                confirmation.className = 'mycarlos-device-confirmation';
                const confirmed = element('input');
                confirmed.type = 'checkbox';
                confirmed.required = true;
                confirmation.append(confirmed, document.createTextNode(text('first.confirm')));
                const submit = element('button', text('first.action'));
                submit.type = 'submit';
                submit.className = 'portal-button portal-button--primary';
                form.append(label, confirmation, submit);
                form.addEventListener('submit', event => {
                    event.preventDefault();
                    if (!form.reportValidity()) return;
                    run('approveFirst', {challengeId: row.challengeId, challengeSha256: row.challengeSha256,
                        fingerprint: input.value, confirmed: String(confirmed.checked)});
                });
                entry.append(form);
            }
            list.append(entry);
        });
    }
    // Refresh reports the patient's earlier requests again each time, so "expired" there is about
    // the past: it is said only when the patient has no approved device and no request can be
    // approved now (#6124).
    function statusLine(state) {
        const refused = Array.isArray(state.refusedRequests) ? state.refusedRequests : [];
        if (!refused.length) return '';
        if (refused.some(reason => reason !== 'challenge_expired')) return text('status.unavailable');
        if (state.devices.some(device => !device.removedAt)) return '';
        return state.pending.some(row => !row.expired) ? '' : text('status.earlierExpired');
    }
    async function run(operation, fields) {
        if (busy) return;
        busy = true;
        panel.setAttribute('aria-busy', 'true');
        if (check) check.disabled = true;
        panel.querySelectorAll('button[type="submit"]').forEach(button => { button.disabled = true; });
        try {
            const state = await request(operation === 'read' ? 'GET' : 'POST', {method: operation, ...fields});
            render(state);
            status.textContent = statusLine(state);
        } catch (failure) {
            // not_recorded: the approval or removal rolled back because its audit entry could not be written. Nothing
            // changed, so the list as shown is still right; say that, and that trying again is safe.
            status.textContent = text(failure && failure.reason === 'not_recorded' ? 'error.notRecorded' : 'status.unavailable');
        } finally {
            busy = false;
            panel.removeAttribute('aria-busy');
            if (check) check.disabled = false;
            panel.querySelectorAll('button[type="submit"]').forEach(button => { button.disabled = false; });
        }
    }
    if (check) check.addEventListener('click', () => run('refresh', {}));
    run('read', {});
}());
