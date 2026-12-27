/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
import {showDialog} from './dialogs.js';
import {el} from './dom.js';
import {say} from './messages.js';

/** A reply that takes longer is treated as lost. The same request can be repeated without a second effect. */
const PATIENCE = 60000;
const PAUSE = 1000;
/** Refusals that CARLOS makes only after it has looked for the receipt. They are true of every attempt of the same request. */
const DECIDED = new Set(['stale', 'check', 'conflict', 'invalid']);

/** A confirmed save names the record that it made and says whether this window can go on. Anything else confirms nothing. */
export const isConfirmation = reply => typeof reply?.record?.id === 'string' && /^[1-9]\d{0,9}$/.test(reply.record.id) &&
    (reply.token === null || typeof reply.token === 'string' && reply.token !== '');

/** Requests to CARLOS, and what their answers mean. */
export class Server {
    /** Receipts of requests of which an answer was lost. */
    #unanswered = new Set();

    constructor(urls) {
        this.context = new URL(urls.save, location.href).pathname.replace(/\/form\/[^/]*$/, '');
    }

    /** CSRFGuard adds its header to XMLHttpRequest only, so it is set here. */
    async #csrf(isNew) {
        const field = document.querySelector('input[name="CSRF-TOKEN"]');
        if (!isNew && (this.token || field?.value)) return this.token || field.value;
        const response = await fetch(this.context + '/csrfguard', {credentials: 'same-origin', redirect: 'manual'});
        this.token = response.ok ? /masterTokenValue\s*=\s*["']([^"']+)["']/.exec(await response.text())?.[1] ?? '' : '';
        return this.token;
    }

    /**
     * Sends JSON once.
     *
     * @return {state, data, file, error, isPage}: ok with data or file; refused with an error, when it is certain that this
     *     attempt did nothing, {@code isPage} when it did not reach the forms at all; signedOut; unknown, when the request may
     *     or may not have been carried out
     */
    async send(url, body, {isLast, isRepeated} = {}) {
        try {
            const csrf = await this.#csrf(isRepeated);
            if (isRepeated && !csrf) return {state: 'signedOut'};
            const headers = {'Content-Type': 'application/json', 'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': csrf};
            const response = await fetch(url, {method: 'POST', headers, body: JSON.stringify(body), credentials: 'same-origin', redirect: 'manual',
                keepalive: isLast === true, signal: isLast ? undefined : AbortSignal.timeout(PATIENCE)});
            const type = response.headers.get('Content-Type') ?? '';
            if (response.type === 'opaqueredirect' || response.status === 401) return {state: 'signedOut'};
            if (type.startsWith('application/pdf') && response.ok) {
                const file = await response.blob();
                // A browser shows the pages that are there and does not say that others are missing.
                if (await file.slice(0, 5).text() !== '%PDF-' || !(await file.slice(-1024).text()).trimEnd().endsWith('%%EOF')) return {state: 'unknown'};
                const name = /filename="?([^";]+)"?/.exec(response.headers.get('Content-Disposition') ?? '')?.[1] ?? 'form.pdf';
                return {state: 'ok', file: new File([file], name, {type: 'application/pdf'})};
            }
            if (type.includes('json')) {
                const data = await response.json();
                if (response.ok) return {state: 'ok', data};
                // Refusals are decided before anything is written. Any other error can also come after it.
                const isRefused = data?.error?.code && (response.status < 500 || response.status === 503);
                return isRefused ? {state: 'refused', error: data.error} : {state: 'unknown'};
            }
            // The sign-in page answers 200; a stale CSRF token answers 403 and recovers after a fresh token; a repeated 403 is a refusal (such as the WAF).
            if (response.ok) return {state: 'signedOut'};
            if (response.status === 403) return isRepeated ? {state: 'refused', error: {code: 'denied'}, isPage: true} : this.send(url, body, {isLast, isRepeated: true});
            return response.status < 500 ? {state: 'refused', error: {code: 'invalid'}, isPage: true} : {state: 'unknown'};
        } catch {
            return {state: 'unknown'};
        }
    }

    /**
     * Sends a request with a receipt, a second time if the answer to the first was lost.
     *
     * <p>An attempt whose answer was lost may have been carried out. A server that is too busy for the repeat, or that does not
     * let the user in, says nothing about it, so that the request stays unknown and has to be repeated with the same receipt.
     *
     * @param isAnswer whether the data of an answer confirm this request; one that does not is as good as lost
     */
    async sendSafely(url, body, isAnswer = () => true) {
        const ask = async () => {
            const result = await this.send(url, body);
            const {state, data, error, isPage} = result;
            const isUnknown = state === 'unknown' || state === 'ok' && !isAnswer(data) ||
                state === 'refused' && this.#unanswered.has(body.receipt) && (isPage || !DECIDED.has(error.code));
            if (isUnknown) this.#unanswered.add(body.receipt);
            else if (state !== 'signedOut') this.#unanswered.delete(body.receipt);
            return isUnknown ? {state: 'unknown', error} : result;
        };
        const first = await ask();
        if (first.state !== 'unknown') return first;
        await new Promise(resolve => { setTimeout(resolve, PAUSE); });
        return ask();
    }
}

/** Shows a printed report inside the form's window: a new window could be blocked after the time the report took. */
export async function showFile(file, title) {
    const address = URL.createObjectURL(file);
    const link = el('a', {href: address, download: file.name, class: 'btn btn-sm btn-outline-secondary', text: say('print.download')});
    const other = el('a', {href: address, target: '_blank', rel: 'opener', class: 'btn btn-sm btn-outline-secondary', text: say('print.newWindow')});
    await showDialog({title, wide: true, body: [el('iframe', {class: 'nf-document', src: address, title}), el('p', {class: 'nf-document-links'}, link, ' ', other)],
        buttons: [{label: say('dialog.close'), value: true, primary: true}]});
    // A window or a download that was just started still reads the address.
    setTimeout(() => URL.revokeObjectURL(address), 60000);
}

