/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

class FormsTimedAutosave {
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

        this.intervalId = window.setInterval(() => this.timerIncrement(), autosaveInterval);

        if (this.formElement) {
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

        if (promptSaveOnClose) {
            window.addEventListener('beforeunload', (event) => this.promptSaveBeforeClose(event));
        }
    }

    promptSaveBeforeClose(event) {
        if (this.changed) {
            event.preventDefault();
            event.returnValue = true;
        }
    }

    timerIncrement() {
        this.idleTime += 1;
        if (this.idleTime > 1 && this.changed) {
            this.saveForm();
        }
    }

    saveForm() {
        if (typeof this.validationMethod === 'function' && this.validationMethod()) {
            this.sendRequest();
            return;
        }
        const suffix = this.lastSavedTime ? ' Last saved at ' + this.lastSavedTime + '.' : '';
        this.setMessageDivs(String(this.validationFailedMessage || '') + suffix);
    }

    sendRequest() {
        if (this.saving || !this.formElement) {
            return;
        }

        this.saving = true;
        const sentVersion = this.changeVersion;
        const formData = new FormData(this.formElement);
        formData.append('submit', 'autosaveAjax');

        const xhr = new XMLHttpRequest();
        xhr.open('POST', this.saveEndpointUrl, true);
        xhr.timeout = 60000;

        let hasBinaryPart = false;
        const stringPairs = [];
        for (const [key, value] of formData.entries()) {
            if (typeof value !== 'string') {
                hasBinaryPart = true;
                break;
            }
            stringPairs.push([key, value]);
        }

        const markUnsaved = (reason) => {
            this.saving = false;
            this.changed = true;
            const lastSavedClause = this.lastSavedTime
                ? ' Last saved at ' + this.lastSavedTime + '.'
                : '';
            this.setMessageDivs(
                'Autosave failed (' + reason + '); your changes are still unsaved.' + lastSavedClause
            );
        };

        xhr.onload = () => {
            if (xhr.status < 200 || xhr.status >= 300) {
                markUnsaved('HTTP ' + xhr.status);
                return;
            }
            let data;
            try {
                data = JSON.parse(xhr.responseText);
            } catch (_parseErr) {
                markUnsaved('invalid JSON response');
                return;
            }

            const validResponse =
                data !== null &&
                typeof data === 'object' &&
                !Array.isArray(data) &&
                data.success === true &&
                Number.isSafeInteger(data.newFormId) &&
                data.newFormId > 0 &&
                typeof data.newNewUrl === 'string' &&
                data.newNewUrl.trim().length > 0 &&
                typeof data.formAutosaveDate === 'string' &&
                data.formAutosaveDate.trim().length > 0;

            if (!validResponse) {
                markUnsaved('unexpected server response');
                return;
            }

            window.history.replaceState({ fromId: data.newFormId }, '', data.newNewUrl);
            this.lastSavedTime = data.formAutosaveDate;
            this.changed = this.changeVersion !== sentVersion;
            this.saving = false;

            const statusMessage = this.changed
                ? 'Autosaved at ' + data.formAutosaveDate + '. New changes are still unsaved.'
                : 'Autosaved at ' + data.formAutosaveDate;
            this.setMessageDivs(statusMessage);
        };

        xhr.onerror = () => markUnsaved('network error');
        xhr.onabort = () => markUnsaved('request aborted');
        xhr.ontimeout = () => markUnsaved('request timed out');

        if (hasBinaryPart) {
            xhr.send(formData);
        } else {
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
            const params = new URLSearchParams();
            for (const [key, value] of stringPairs) {
                params.append(key, value);
            }
            xhr.send(params.toString());
        }
    }

    setMessageDivs(message) {
        const messageDivs = document.getElementsByName(this.messageDivName);
        if (!messageDivs) {
            return;
        }
        for (let i = 0; i < messageDivs.length; i += 1) {
            messageDivs[i].innerText = message;
        }
    }

    setChangedFalse() {
        this.changed = false;
    }
}

if (typeof module !== 'undefined' && module.exports) {
    module.exports = FormsTimedAutosave;
}
