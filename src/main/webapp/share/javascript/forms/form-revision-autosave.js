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
 * An append-only editor advances its form identity, choices and saved reports
 * together. Keep the shared idle clock, validation and notices. The supplied
 * captureRevision callback owns the mapping from posted fields to controls.
 */
class RevisionedFormAutosave extends FormsTimedAutosave {
    #editVersion = 0;
    #reviewRequired = false;
    // Refreshed chart data differs from a saved report but should not cause a timed save by itself.
    demographicsRefreshed = false;
    #pausedControls = null;
    #manualAttempt = 0;
    manualPending = false;
    saveBlocked = '';

    constructor({formId, interval, endpoint, validate, invalidMessage, status, captureRevision}) {
        super(formId, interval, endpoint, validate, invalidMessage, status, true);
        this.captureRevision = captureRevision;
        if (captureRevision) {
            // The general timer marks any keydown. Only edits count towards the
            // clinical snapshot. Tab and keyboard activation of Print must not save.
            const edited = event => this.formChangedEvent(event);
            this.formElement.addEventListener('input', edited);
            this.formElement.addEventListener('change', edited);
        }
    }

    // Do not replay a cancelled submission or a retained edit just because the clock ticks.
    // The next edit starts a new idle period. A change on blur may describe the same values.
    pauseUntilEdit() {
        clearInterval(this.intervalId);
        this.#pausedControls = this.captureControls();
    }

    formChangedEvent(event) {
        if (this.#pausedControls && !this.manualPending && !this.saveBlocked && !this.#reviewRequired) {
            // Confirming a preselected hint counts even though its checkbox has not moved.
            if (event && this.#pausedControls()) return;
            this.#pausedControls = null;
            this.idleTime = 0;
            this.intervalId = setInterval(() => this.timerIncrement(), this.autosaveInterval);
        }
        this.#editVersion++;
        this.changed = true;
    }

    timerIncrement() {
        if (this.#pausedControls) return;
        this.hasEdits();
        super.timerIncrement();
    }

    promptSaveBeforeClose(event) {
        this.changed = this.manualPending || this.hasEdits();
        super.promptSaveBeforeClose(event);
    }

    saveForm() {
        if (!this.saving && !this.saveBlocked && !this.#reviewRequired) super.saveForm();
    }

    hasEdits() {
        if (this.matchesSaved) this.changed = this.#reviewRequired || !this.matchesSaved();
        return this.changed;
    }

    // Shortcuts and imports may set controls without firing input. Never trigger
    // the formdata choice filters just to determine whether a screen has changed.
    captureControls() {
        const fields = Array.from(this.formElement.elements)
            .filter(field => field.name && !['hidden', 'button', 'submit', 'reset'].includes(field.type))
            .map(field => [field, field.value, field.checked]);
        const version = this.#editVersion;
        return () => version === this.#editVersion &&
            fields.every(([field, value, checked]) => field.value === value && field.checked === checked);
    }

    prepareRevision(data) {
        const version = this.changeVersion;
        if (!this.captureRevision) return () => this.changeVersion === version;
        const unchanged = this.captureControls();
        const apply = this.captureRevision(data);
        // Only a validated receipt can advance the controls and reveal saved reports.
        return id => {
            apply(id);
            this.matchesSaved = unchanged;
            this.demographicsRefreshed = false;
            for (const space of this.formElement.querySelectorAll('[data-graph-placeholder]')) space.remove();
            for (const link of this.formElement.querySelectorAll('[data-saved-graph][hidden]')) {
                link.hidden = false;
            }
            return unchanged();
        };
    }

    // Print waits for a timed receipt. Compare the same controls as the receipt,
    // including deliberate choice changes and excluding unconfirmed display hints.
    hasUnsavedEntries() {
        return this.saving || this.hasEdits();
    }

    reportBlocked() {
        if (this.actionPending()) return true;
        return (this.demographicsRefreshed || this.hasEdits()) && !window.confirm(this.formElement.dataset.savedReport);
    }

    // A timed writer returns a query for the current editor. Reject ambiguous
    // revisions before changing the URL, the hidden form fields or the choice baseline.
    validRevision(data) {
        const query = data.newNewUrl;
        if (data.newFormId > 2_147_483_647 || !query.startsWith('?') || query.includes('#')) return false;
        const params = new URLSearchParams(query);
        const ids = params.getAll('formId');
        const field = name => this.formElement.elements.namedItem(name)?.value;
        return ids.length === 1 && ids[0] === String(data.newFormId) && data.newFormId > Number(field('formId'))
            && new Set(params.keys()).size === params.size
            && (!params.has('demographic_no') || params.get('demographic_no') === field('demographic_no'))
            && (!params.has('formname') || params.get('formname') === field('form_class'));
    }

    /** Never automatically replay a revision whose commit status is unknown. */
    sendRequest() {
        if (this.saving || this.saveBlocked || this.#reviewRequired) return;
        this.saving = true;
        try {
            const data = new FormData(this.formElement);
            const acknowledge = this.prepareRevision(data);
            const request = new XMLHttpRequest();
            request.open('POST', this.saveEndpointUrl.replace(/\/form\/SaveForm$/, '/form/AutosaveForm'), true);
            request.timeout = 60000;
            for (const name of ['error', 'abort', 'timeout']) {
                request.addEventListener(name, () => this.timedFailure());
            }
            request.addEventListener('load', () => this.acceptTimed(request, acknowledge));
            // Text-only records can exceed the servlet multipart part limit.
            if (Array.from(data.values()).every(value => typeof value === 'string')) {
                request.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
                request.send(new URLSearchParams(data).toString());
            } else {
                request.send(data);
            }
        } catch {
            this.timedFailure();
        }
    }

    timedFailure() {
        if (this.captureRevision) return this.stopWrites(this.formElement.dataset.unconfirmedSave);
        this.saving = false;
        this.changed = true;
        this.setMessageDivs('Autosave failed. Changes are still unsaved.');
    }

    // A server that explicitly rejected a stale revision asks us to reopen.
    // Completely unconfirmed requests remain visible for review as well.
    refused(request, advice) {
        if (request.status === 409 && request.getResponseHeader('X-Native-Reopen') === '1') {
            if (this.captureRevision) {
                this.stopWrites(advice);
            } else {
                if (!this.showAdvice(advice)) return false;
                clearInterval(this.intervalId);
                this.changed = true;
                this.saving = false;
            }
            return true;
        }
        if (this.captureRevision && request.status === 422) {
            // Validation rejected this revision before persistence. Let the user correct it.
            this.pauseUntilEdit();
            this.saving = false;
            this.changed = true;
            this.announce(this.formElement.dataset.failedSave);
            this.requestFinished(false);
            return true;
        }
        if (this.captureRevision && request.status === 503) {
            const notice = SavedFormRevision.failure(request);
            if (notice) {
                this.stopWrites(notice);
                return true;
            }
        }
        return false;
    }

    acceptTimed(request, acknowledge) {
        try {
            if (this.refused(request, this.formElement.dataset?.staleAutosave)) return;
            if (request.status < 200 || request.status >= 300) return this.timedFailure();
            const receipt = JSON.parse(request.responseText);
            if (receipt?.success !== true || !Number.isSafeInteger(receipt.newFormId) || receipt.newFormId <= 0
                || typeof receipt.newNewUrl !== 'string' || !receipt.newNewUrl.trim()
                || typeof receipt.formAutosaveDate !== 'string' || !receipt.formAutosaveDate.trim()
                || (this.captureRevision && !this.validRevision(receipt))) {
                return this.timedFailure();
            }
            this.changed = !acknowledge(receipt.newFormId);
            const reloadWarning = this.updateLocation(receipt.newFormId, receipt.newNewUrl);
            this.lastSavedTime = receipt.formAutosaveDate;
            this.lastsavedDateString = this.lastSavedTime;
            this.saving = false;
            const detail = this.changed ? '. New changes are still unsaved.' : '';
            this.setMessageDivs(`Autosaved at ${this.lastSavedTime}${detail}${reloadWarning}`);
        } catch {
            return this.timedFailure();
        }
        this.requestFinished(true);
    }

    // The timed query uses formname. A visit redisplayed after Save instead
    // requires form_link. Use the same read route as the native form renderer.
    updateLocation(formId, timedQuery) {
        if (this.captureRevision) {
            return SavedFormRevision.updateLocation(this.formElement, this.saveEndpointUrl, formId);
        }
        window.history.replaceState({formId}, '', timedQuery);
        return '';
    }

    actionPending() {
        if (!this.saving) return false;
        this.announce(this.formElement.dataset.pendingSave);
        return true;
    }

    manualBlocked() {
        if (!this.saveBlocked && !this.#reviewRequired) return this.actionPending();
        this.announce(this.saveBlocked);
        return true;
    }

    stopWrites(message) {
        clearInterval(this.intervalId);
        this.saveBlocked = message || this.formElement.dataset.unconfirmedSave;
        this.#reviewRequired = true;
        this.changed = true;
        this.saving = false;
        this.announce(this.saveBlocked);
        this.requestFinished(false);
    }

    // Manual requests use the existing form action and the CSRF-aware CARLOS transport.
    // Build the choice baseline from the same filtered fields the server will receive.
    manualSnapshot(action) {
        const endpoint = SavedFormRevision.local(this.saveEndpointUrl);
        if (!endpoint.endsWith('/form/SaveForm') || !['save', 'exit'].includes(action)) {
            throw new Error('Invalid form action');
        }
        const form = this.formElement;
        const data = new FormData(form);
        const params = new URLSearchParams();
        for (const [key, value] of data) {
            if (typeof value !== 'string') throw new Error('Invalid form part');
            params.append(key, value.replaceAll(/\r\n?|\n/g, '\r\n'));
        }
        // The legacy redirect has no appointment parameter. Keep it in the POST.
        const expected = new URLSearchParams({submit: action});
        for (const name of ['demographic_no', 'formId', 'form_link']) {
            if (params.getAll(name).length !== 1 || !params.get(name)) throw new Error('Missing form identity');
            expected.set(name, params.get(name));
        }
        const url = action === 'exit'
            ? endpoint.replace(/\/form\/SaveForm$/, '/form/SaveFormAndClose')
            : endpoint;
        return {endpoint, url, params, expected,
            acknowledge: this.prepareRevision(data)};
    }

    static manualReceipt(request, snapshot) {
        const type = request.getResponseHeader('Content-Type')?.split(';')[0].trim().toLowerCase();
        if (request.status < 200 || request.status >= 300 || type !== 'application/json'
            || request.responseURL !== new URL(snapshot.url, location.origin).href) {
            throw new Error('Missing save receipt');
        }
        const result = JSON.parse(request.responseText);
        SavedFormRevision.verify(result, snapshot.expected, snapshot.url);
        if (result.formId <= Number(snapshot.expected.get('formId'))) throw new Error('Superseded revision');
        // Legacy Save omits the appointment on its verified redirect. Keep subsequent
        // measurements linked to the original encounter, as FormForwardNamedController does.
        const appointment = snapshot.params.get('appointmentNo');
        if (result.action === 'save' && /^[1-9]\d{0,8}$/.test(appointment)) {
            const target = new URL(result.redirect, location.origin);
            target.searchParams.set('appointmentNo', appointment);
            result.redirect = target.pathname + target.search;
        }
        return result;
    }

    async submitManual(action, restore) {
        if (this.manualBlocked()) return;
        this.#manualAttempt++;
        const form = this.formElement;
        this.saving = true;
        this.manualPending = true;
        let snapshot;
        let result;
        try {
            if (!form.dispatchEvent(new SubmitEvent('submit', {bubbles: true, cancelable: true}))) {
                throw new Error('Submission cancelled');
            }
            snapshot = this.manualSnapshot(action);
            form.inert = true;
            const request = await SavedFormRevision.request(snapshot.url, snapshot.params);
            if (this.refused(request, form.dataset.staleSave)) return;
            result = RevisionedFormAutosave.manualReceipt(request, snapshot);
        } catch {
            // A request may have committed even if the reply was lost. Never replay it.
            if (snapshot) return this.stopWrites(form.dataset.unconfirmedSave);
            this.pauseUntilEdit();
            this.changed = true;
            this.announce(form.dataset.failedSave);
            return;
        } finally {
            form.inert = false;
            this.saving = false;
            this.manualPending = false;
            restore?.();
        }
        this.finishManual(snapshot, result);
    }

    finishManual(snapshot, result) {
        const messages = this.formElement.dataset;
        if (!snapshot.acknowledge(result.formId)) {
            this.pauseUntilEdit();
            this.changed = true;
            this.announceRetainedDraft(result);
            return;
        }
        clearInterval(this.intervalId);
        this.changed = false;
        this.saveBlocked = messages.savedForm;
        this.setMessageDivs(messages.savedForm);
        try {
            if (result.action === 'exit') window.completeEncounterForm(window, String(result.patient), '');
            else location.assign(result.redirect);
        } catch {
            // The save was acknowledged even if the window could not close or navigate.
            this.announce(messages.savedForm);
        }
    }

    announceRetainedDraft(result) {
        const messages = this.formElement.dataset;
        const notice = messages.newerEdits + this.updateLocation(result.formId);
        const warning = notice + ' ' + messages.reloadChart;
        const attempt = this.#manualAttempt;
        const warnLater = () => {
            // A late panel response must never replace advice from a subsequent save.
            if (this.#manualAttempt === attempt && this.#pausedControls && !this.saving && !this.saveBlocked) this.announce(warning);
        };
        let refreshed;
        try {
            refreshed = window.refreshEncounterForms(window, String(result.patient), warnLater);
        } catch {
            refreshed = false;
        }
        this.announce(refreshed === false ? warning : notice);
    }

    announce(message) {
        if (!this.showAdvice(message)) window.alert(message);
    }

    showAdvice(message) {
        if (!message) return false;
        const notices = Array.from(document.getElementsByName(this.messageDivName));
        for (const notice of notices) {
            notice.setAttribute('role', 'alert');
            notice.innerText = message;
        }
        return notices.some(notice => notice.getClientRects().length > 0);
    }

}
