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
'use strict';

/**
 * Where a saved revision of an original form page is, and how the answer to its save is checked. The routes and the
 * receipt are those of FrmController. form-revision-autosave.js decides what the user is told.
 */
class SavedFormRevision {
    /** Only a path of this application is ever called or opened. */
    static local(path) {
        if (typeof path !== 'string' || !/^\/(?!\/)/.test(path) || /[\\\s]/.test(path) ||
            new URL(path, location.origin).origin !== location.origin) throw new Error('Invalid local route');
        return path;
    }

    /** Resolves with every answer of the server, also a refusal. Rejects when nobody knows whether the record was saved. */
    static request(url, params) {
        return new Promise((resolve, reject) => {
            const request = new XMLHttpRequest();
            request.open('POST', SavedFormRevision.local(url));
            request.timeout = 60000;
            request.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
            // Asks for a receipt instead of the redirect to the saved page.
            request.setRequestHeader('X-Native-Manual', '1');
            request.onload = () => resolve(request);
            request.onerror = request.onabort = request.ontimeout = () => reject(new Error('Request failed'));
            request.send(new URLSearchParams(params).toString());
        });
    }

    // A committed in-place save must reload its revision, even on a newly opened form.
    // Only the existing chart route belongs in history. Never copy the draft.
    static updateLocation(form, endpoint, formId) {
        try {
            const route = SavedFormRevision.local(endpoint);
            if (!route.endsWith('/form/SaveForm')) throw new Error('Invalid save endpoint');
            const url = new URL('forwardname', location.origin + route);
            for (const name of ['form_link', 'demographic_no', 'formId', 'appointmentNo']) {
                const input = form.elements.namedItem(name);
                // The encounter chart uses zero when the visit has no appointment.
                if (name === 'appointmentNo' && (!input?.value || input.value === '0')) continue;
                if (!input?.value || name !== 'form_link' && !/^[1-9]\d*$/.test(input.value))
                    throw new Error('Invalid saved chart reference');
                url.searchParams.set(name, input.value);
            }
            if (url.searchParams.get('formId') !== String(formId)) throw new Error('Saved revision mismatch');
            history.replaceState({formId}, '', url);
            return '';
        } catch {
            const warning = form?.dataset?.addressWarning?.trim();
            return ' ' + (warning || 'Reload could open an older revision. Reopen the saved form from the chart.');
        }
    }

    /** The receipt names a new record of this patient, and leads to this form and no other address. */
    static verify(result, params, endpoint) {
        const identifier = id => Number.isSafeInteger(id) && id > 0 && id <= 2147483647;
        if (!identifier(result?.formId) || !identifier(result.patient) ||
                String(result.formId) === params.get('formId') ||
                String(result.patient) !== params.get('demographic_no') ||
                result.action !== params.get('submit') || !['save', 'exit'].includes(result.action))
            throw new Error('Unexpected saved revision');
        if (result.action === 'exit') {
            if (!endpoint.endsWith('/form/SaveFormAndClose') || Object.hasOwn(result, 'redirect')) {
                throw new Error('Unexpected redirect');
            }
            return;
        }
        const url = new URL(SavedFormRevision.local(result.redirect), location.origin);
        const query = url.searchParams;
        if (!endpoint.endsWith('/form/SaveForm') || url.pathname !== new URL('FormSaved', location.origin + endpoint).pathname ||
                url.hash || !query.get('form_link') || query.has('saved') ||
                !params.has('nextPage') && query.get('form_link') !== params.get('form_link') ||
                query.get('demographic_no') !== String(result.patient) || query.get('formId') !== String(result.formId) ||
                query.get('appointmentNo') !== params.get('appointmentNo') ||
                new Set(query.keys()).size !== query.size || query.size !== (params.has('appointmentNo') ? 4 : 3))
            throw new Error('Unexpected saved form location');
    }

    /** What the error page of CARLOS says about the storage of the forms, or nothing. */
    static failure(response) {
        if (response.status !== 503 || !response.getResponseHeader('Content-Type')?.startsWith('text/html')) return '';
        const page = new DOMParser().parseFromString(response.responseText, 'text/html');
        return page.querySelector('#native-form-time, #native-form-storage')?.textContent.trim() || '';
    }
}
