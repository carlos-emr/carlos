/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

/**
 * Timed idle autosave controller for clinical encounter forms.
 *
 * <p>Monitors user input events on the target form, saves asynchronously after
 * two consecutive idle timer ticks when changes are pending, prevents overlapping
 * in-flight requests, and preserves dirty state if edits occur while a request is
 * in flight or if the server rejects the payload.</p>
 *
 * @since 2026-12-19
 */
class FormsTimedAutosave {
    /**
     * Creates a new timed autosave controller and attaches DOM and timer hooks.
     *
     * @param {string} formId DOM identifier of the target form element
     * @param {number} autosaveInterval interval duration in milliseconds
     * @param {string} saveEndpointUrl server URL receiving autosave POST requests
     * @param {Function} validationMethod predicate returning truthy when the form is valid to save
     * @param {string} validationFailedMessage text displayed when validation fails
     * @param {string} messageDivName element name attribute of status message containers
     * @param {boolean} [promptSaveOnClose=false] whether to warn on page unload when unsaved changes exist
     */
    constructor(
        formId,
        autosaveInterval,
        saveEndpointUrl,
        validationMethod,
        validationFailedMessage,
        messageDivName,
        promptSaveOnClose = false
    ) {
        this.formElement = document.getElementById(formId);
        this.autosaveInterval = autosaveInterval;
        this.saveEndpointUrl = saveEndpointUrl;
        this.validationMethod = validationMethod;
        this.validationFailedMessage = validationFailedMessage;
        this.messageDivName = messageDivName;
        this.idleTime = 0;
        this.changed = false;
        this.saving = false;
        this.changeVersion = 0;
        this.lastSavedTime = '';
        this.lastsavedDateString = '';
        this.storedEntries = null;
        this.afterRequest = null;

        this.intervalId = setInterval(() => this.timerIncrement(), autosaveInterval);

        if (this.formElement && typeof this.formElement.addEventListener === 'function') {
            const markDirty = () => {
                this.changeVersion += 1;
                this.changed = true;
            };
            this.formElement.addEventListener('input', markDirty);
            this.formElement.addEventListener('change', markDirty);
            this.formElement.addEventListener('keydown', markDirty);
            this.formElement.addEventListener('dataChanged', () => {
                this.idleTime = 0;
            });
        }

        if (promptSaveOnClose && typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
            window.addEventListener('beforeunload', (event) => this.promptSaveBeforeClose(event));
        }
    }

    /**
     * Prompts the user before closing the page when unsaved form edits exist.
     *
     * @param {Event} event browser beforeunload event
     */
    promptSaveBeforeClose(event) {
        if (this.changed && event) {
            if (typeof event.preventDefault === 'function') {
                event.preventDefault();
            }
            event.returnValue = true;
        }
    }

    /**
     * Advances the idle counter and initiates an autosave once the form has been
     * idle for more than one interval with pending changes.
     */
    timerIncrement() {
        this.idleTime += 1;
        if (this.idleTime > 1 && this.changed) {
            this.saveForm();
        }
    }

    /**
     * Validates the form and triggers an asynchronous save request, or updates
     * status banners when validation fails.
     */
    saveForm() {
        // Only the outstanding request may finish a pending Print while it is saving.
        if (this.saving) {
            return;
        }
        const isValid = typeof this.validationMethod === 'function' ? Boolean(this.validationMethod()) : true;
        if (isValid) {
            this.sendRequest();
        } else {
            const detail = this.lastSavedTime
                ? `${this.validationFailedMessage} Last autosaved at ${this.lastSavedTime}.`
                : this.validationFailedMessage;
            this.setMessageDivs(detail);
            this.requestFinished(false);
        }
    }

    /**
     * Submits the current form payload asynchronously while enforcing single-flight
     * execution, dual URL-encoded vs. multipart encoding, and strict JSON response
     * schema verification.
     */
    sendRequest() {
        if (this.saving) {
            return;
        }
        this.saving = true;
        const sentVersion = this.changeVersion;
        const sentEntries = this.entriesText();

        const formData = new FormData(this.formElement);
        formData.append('submit', 'autosaveAjax');

        const xhr = new XMLHttpRequest();
        xhr.timeout = 60000;
        xhr.open('POST', this.saveEndpointUrl, true);

        const markFailure = (prefix) => {
            this.saving = false;
            this.changed = true;
            const priorSaved = this.lastSavedTime ? ` Last autosaved at ${this.lastSavedTime}.` : '';
            this.setMessageDivs(`${prefix} Changes are still unsaved.${priorSaved}`);
            this.requestFinished(false);
        };

        xhr.addEventListener('load', () => {
            if (xhr.status < 200 || xhr.status >= 300) {
                markFailure('Autosave failed.');
                return;
            }

            let data;
            try {
                data = JSON.parse(xhr.responseText);
            } catch (_parseErr) {
                markFailure('Autosave failed.');
                return;
            }

            const validResponse = data !== null
                && typeof data === 'object'
                && data.success === true
                && Number.isSafeInteger(data.newFormId)
                && data.newFormId > 0
                && typeof data.newNewUrl === 'string'
                && data.newNewUrl.trim().length > 0
                && typeof data.formAutosaveDate === 'string'
                && data.formAutosaveDate.trim().length > 0;

            if (!validResponse) {
                markFailure('Autosave failed.');
                return;
            }

            if (typeof window !== 'undefined'
                && window.history
                && typeof window.history.replaceState === 'function') {
                window.history.replaceState({ formId: data.newFormId }, '', data.newNewUrl);
            }

            // Every save writes a new record. Print sends this field, so it must name the newest one.
            const recordNumber = this.formElement.elements && this.formElement.elements.formId;
            if (recordNumber) {
                recordNumber.value = String(data.newFormId);
            }
            this.storedEntries = sentEntries;

            this.lastSavedTime = data.formAutosaveDate;
            this.lastsavedDateString = data.formAutosaveDate;
            this.changed = this.changeVersion !== sentVersion;
            this.saving = false;

            const savedNotice = this.changed
                ? `Autosaved at ${data.formAutosaveDate}. New changes are still unsaved.`
                : `Autosaved at ${data.formAutosaveDate}`;
            this.setMessageDivs(savedNotice);
            this.requestFinished(true);
        });

        xhr.addEventListener('error', () => {
            markFailure('Autosave encountered a network error.');
        });

        xhr.addEventListener('abort', () => {
            markFailure('Autosave was aborted.');
        });

        xhr.addEventListener('timeout', () => {
            markFailure('Autosave timed out.');
        });

        let hasBinaryValue = false;
        const stringEntries = [];
        const iterator = typeof formData.entries === 'function' ? formData.entries() : formData;
        for (const pair of iterator) {
            if (typeof pair[1] !== 'string') {
                hasBinaryValue = true;
                break;
            }
            stringEntries.push([pair[0], pair[1]]);
        }

        if (hasBinaryValue) {
            xhr.send(formData);
        } else {
            const params = new URLSearchParams();
            for (let i = 0; i < stringEntries.length; i += 1) {
                params.append(stringEntries[i][0], stringEntries[i][1]);
            }
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
            xhr.send(params.toString());
        }
    }

    /**
     * Returns the entries on the page as text, to compare them with the stored record. The record
     * number and the CSRF token are left out because they change without an edit.
     *
     * @returns {string} URL-encoded form entries
     */
    entriesText() {
        const entries = new URLSearchParams();
        for (const [name, value] of new FormData(this.formElement)) {
            if (name !== 'formId' && name !== 'CSRF-TOKEN') {
                entries.append(name, value);
            }
        }
        return entries.toString();
    }

    /**
     * Notes that the stored record holds what the page shows. A page calls this after it has filled
     * in its own default answers, which are not edits. Anything already edited stays unsaved.
     */
    markStored() {
        if (!this.changed) {
            this.storedEntries = this.entriesText();
        }
    }

    /**
     * Tells whether the page holds entries that the stored record does not. Unlike the changed flag,
     * this ignores keys that alter nothing and notices values that a script filled in.
     *
     * @returns {boolean} true when reading the stored record would miss something
     */
    hasUnsavedEntries() {
        return this.storedEntries === null ? this.changed : this.entriesText() !== this.storedEntries;
    }

    /**
     * Stores unsaved entries before an action that reads the stored record, such as Print.
     *
     * @param {Function} onStored called once the stored record, named by the form's formId, is complete
     * @param {Function} onFailure called when the entries could not be stored
     */
    saveThen(onStored, onFailure) {
        if (!this.hasUnsavedEntries()) {
            onStored();
            return;
        }
        // The user may edit during any request. Recheck the entries and validate each new snapshot.
        this.afterRequest = (stored) => {
            if (stored) {
                this.saveThen(onStored, onFailure);
            } else {
                onFailure();
            }
        };
        this.saveForm();
    }

    /**
     * Runs the action that waits for the save request, if there is one.
     *
     * @param {boolean} stored whether the request stored the entries
     */
    requestFinished(stored) {
        const next = this.afterRequest;
        this.afterRequest = null;
        if (next) {
            next(stored);
        }
    }

    /**
     * Updates all status message elements using plain text only (never innerHTML).
     *
     * @param {string} message status message text
     */
    setMessageDivs(message) {
        const containers = document.getElementsByName(this.messageDivName);
        if (!containers) {
            return;
        }
        for (let i = 0; i < containers.length; i += 1) {
            containers[i].innerText = message;
        }
    }

    /**
     * Clears the pending unsaved-changes flag (e.g. immediately prior to an explicit Save submit).
     */
    setChangedFalse() {
        this.changed = false;
    }
}
