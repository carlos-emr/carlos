/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let dirty = false;
    let isSaving = false;
    let isLoadingVersions = false;
    let conflictBlocked = false;
    let saveUnconfirmed = false;
    let oversizedText = null;
    let lastSavedText = '';
    let nextVersionsOffset = null;
    let scratchSaveUrl = '';
    let showVersionUrl = '';
    let listVersionsUrl = '';
    const utf8Encoder = typeof TextEncoder !== 'undefined' ? new TextEncoder() : null;

    function scratchDatasetValue(key, fallback) {
        const form = document.getElementById('scratch');
        const raw = form && form.dataset ? Number(form.dataset[key]) : Number.NaN;
        return Number.isFinite(raw) && raw >= 0 ? raw : fallback;
    }

    function currentVersionsOffset() {
        if (nextVersionsOffset === null) {
            nextVersionsOffset = scratchDatasetValue('versionsOffset', 0);
        }
        return nextVersionsOffset;
    }

    function measureUtf8Bytes(value) {
        if (!value) {
            return 0;
        }
        const wireValue = value.replace(/\r?\n/g, '\r\n');
        return utf8Encoder ? utf8Encoder.encode(wireValue).length : wireValue.length;
    }

    function setDirty() {
        const editor = document.getElementById('thetext');
        const currentValue = editor ? editor.value : '';
        const byteLen = measureUtf8Bytes(currentValue);
        const byteCounter = typeof document.querySelector === 'function'
            ? document.querySelector('#byteCounter') : null;
        if (byteCounter) {
            const maxScratchUtf8Bytes = scratchDatasetValue('maxBytes', 16777215);
            byteCounter.textContent = byteLen.toLocaleString() + ' / ' + maxScratchUtf8Bytes.toLocaleString() + ' bytes';
            byteCounter.style.color = byteLen > maxScratchUtf8Bytes ? '#b02a37' : '#666';
        }
        dirty = saveUnconfirmed || currentValue !== lastSavedText;
        document.getElementById('dirty').value = String(dirty);
        document.getElementById('savebutton').disabled = !dirty || isSaving || isLoadingVersions || conflictBlocked;
        const historyButton = document.getElementById('loadMoreVersions');
        if (historyButton) {
            historyButton.disabled = isSaving || isLoadingVersions;
        }
        if (dirty) {
            document.getElementById('lastSavedTimestamp').textContent = 'Unsaved changes';
        }
    }

    function fixHeightOfTheText() {
        const editor = document.getElementById('thetext');
        if (editor) {
            editor.style.height = Math.max(200, window.innerHeight - editor.offsetTop - 80) + 'px';
        }
    }

    function autoSave() {
        // Text that was too large to send is not tried again every 30 seconds;
        // an edit, Save or Retry tries again.
        if (dirty && !isSaving && !conflictBlocked
                && document.getElementById('thetext').value !== oversizedText) {
            return checkScratch();
        }
        return undefined;
    }

    // The packaged web application firewall refuses a form post whose encoded
    // body is larger than its SecRequestBodyNoFilesLimit (data-max-request-bytes),
    // with an HTML 400 this page could only report as a failed save, and
    // autosave would then resend it every 30 seconds. Percent-encoding makes the
    // body up to several times the size of the text (line breaks, punctuation,
    // non-Latin letters), so the request limit is met long before the column's
    // (data-max-bytes). The body measured is the one sent, so only text the
    // firewall would refuse is refused here.
    function refuseOversizedSave(text) {
        oversizedText = text;
        showErrorMessage('This scratchpad is too large to save. Your unsaved text has been kept; shorten it, or move part of it into a document, then save again.');
    }

    function buildFormParams(form, submittedText) {
        const params = new URLSearchParams();
        if (typeof FormData === 'function') {
            const formData = new FormData(form);
            for (const [name, value] of formData) {
                params.append(name, name === 'scratchpad' ? submittedText.replace(/\r?\n/g, '\r\n') : String(value));
            }
        } else {
            params.append('id', document.getElementById('curr_id').value);
            params.append('dirty', document.getElementById('dirty').value);
            params.append('scratchpad', submittedText.replace(/\r?\n/g, '\r\n'));
        }
        return params;
    }

    async function checkScratch() {
        if (isSaving || isLoadingVersions || conflictBlocked) {
            return;
        }
        const form = document.getElementById('scratch');
        const submittedText = document.getElementById('thetext').value;
        const submittedId = Number(document.getElementById('curr_id').value);
        const params = buildFormParams(form, submittedText);
        // URLSearchParams serializes spaces as "+" and non-ASCII bytes as percent escapes,
        // so the string length matches the encoded byte count sent on the wire.
        const body = params.toString();
        if (body.length > scratchDatasetValue('maxRequestBytes', 16777216)) {
            refuseOversizedSave(submittedText);
            return;
        }
        oversizedText = null;
        isSaving = true;
        setDirty();
        document.getElementById('saveError').hidden = true;
        try {
            const response = await carlosPage.send(scratchSaveUrl, params);
            const result = await response.json();
            isSaving = false;
            // HTML form serialization uses CRLF, while textarea.value uses LF.
            // Normalize only line endings; plus signs, percent escapes, entities
            // and leading/trailing whitespace remain literal user text.
            const savedText = result && typeof result.text === 'string'
                ? result.text.replace(/\r\n?/g, '\n') : null;
            if (!result || result.success !== true || !/^[1-9]\d*$/.test(String(result.id))
                    || Number(result.id) < submittedId || savedText !== submittedText) {
                showErrorMessage('The server did not confirm this save. Your unsaved text has been kept; please retry.');
                return;
            }
            document.getElementById('curr_id').value = result.id;
            lastSavedText = savedText;
            saveUnconfirmed = false;
            setDirty();
            if (!dirty) {
                document.getElementById('lastSavedTimestamp').textContent = 'Last saved: ' + new Date().toLocaleString();
            }
            const versions = document.getElementById('scratchVersions');
            if (!Array.from(versions.options).some((option) => option.value === String(result.id))) {
                versions.add(new Option(new Date().toLocaleString(), result.id), 1);
                nextVersionsOffset = currentVersionsOffset() + 1;
            }
            try {
                const opener = carlosPage.opener();
                if (opener && typeof opener.callRefreshTabAlerts === 'function') {
                    opener.callRefreshTabAlerts('oscar_scratch');
                }
            } catch {
                // The schedule may have closed or navigated; the save itself succeeded.
                console.warn('Could not refresh the schedule scratchpad indicator');
            }
        } catch (error) {
            isSaving = false;
            const status = error && error.status;
            conflictBlocked = status === 409;
            if (conflictBlocked) {
                showErrorMessage('Another window changed this scratchpad. Your unsaved text is still below. Open the current scratchpad, compare both notes, and copy over the changes you want to keep. This window will not overwrite the newer version.');
            } else if (status === 413) {
                // nginx's client_max_body_size, if an operator lowered it.
                refuseOversizedSave(submittedText);
            } else if (status === 400 && measureUtf8Bytes(submittedText) > scratchDatasetValue('maxBytes', 16777215)) {
                showErrorMessage('Scratchpad text exceeds the maximum size of '
                    + scratchDatasetValue('maxBytes', 16777215) + ' UTF-8 bytes. Your unsaved text has been kept.');
            } else if (status === 401) {
                showErrorMessage('Your session has ended. Your unsaved text has been kept; please sign in again.');
            } else {
                showErrorMessage(status === 'timeout'
                    ? 'Save timed out. Your unsaved text has been kept; please retry.'
                    : 'Save failed. Your unsaved text has been kept; please retry.');
            }
        }
    }

    function showErrorMessage(message) {
        // A timeout may arrive after the database committed. Even if the user
        // undid their typing meanwhile, that current text is not confirmed saved.
        saveUnconfirmed = true;
        setDirty();
        document.getElementById('saveErrorText').textContent = message;
        document.getElementById('saveError').hidden = false;
        document.getElementById('openCurrentScratch').hidden = !conflictBlocked;
        document.getElementById('retryScratch').hidden = conflictBlocked;
        document.getElementById('lastSavedTimestamp').textContent = 'Not saved';
        document.getElementById('savebutton').disabled = conflictBlocked;
    }

    function openCurrentScratch() {
        window.open(scratchSaveUrl, '_blank', 'width=900,height=700,scrollbars=yes');
    }

    function scratchpadVersionChanged() {
        // History windows must never reload an editor containing unsaved text.
        if (!dirty && !isSaving) {
            window.location.reload();
        }
    }

    function showVersion(id) {
        if (!/^[1-9]\d*$/.test(id)) {
            return;
        }
        const win = window.open(showVersionUrl + '?id=' + encodeURIComponent(id),
            'scratchPadVersion', 'width=' + window.innerWidth + ',height=' + window.innerHeight + ',toolbar=no,scrollbars=yes');
        if (win) {
            win.focus();
        }
    }

    async function loadOlderVersions() {
        const btn = typeof document.querySelector === 'function'
            ? document.querySelector('#loadMoreVersions') : null;
        if (!btn || btn.disabled || isSaving || isLoadingVersions) {
            return;
        }
        isLoadingVersions = true;
        setDirty();
        const form = document.getElementById('scratch');
        const offset = currentVersionsOffset();
        const versionsPageSize = scratchDatasetValue('versionsPageSize', 50);
        const query = new URLSearchParams({
            offset: String(offset),
            limit: String(versionsPageSize),
            historyDay: form.dataset.historyDay || ''
        });
        try {
            const response = await carlosPage.get(listVersionsUrl + '?' + query.toString());
            const result = await response.json();
            if (result && result.success === true && Array.isArray(result.versions)) {
                const versions = document.getElementById('scratchVersions');
                if (result.historyReset) {
                    versions.options.length = 1;
                }
                if (typeof result.historyDay === 'string') {
                    form.dataset.historyDay = result.historyDay;
                }
                const existing = new Set(Array.from(versions.options).map((o) => o.value));
                result.versions.forEach((item) => {
                    if (item && item.id && !existing.has(String(item.id))) {
                        versions.add(new Option(item.label || item.id, String(item.id)));
                        existing.add(String(item.id));
                    }
                });
                nextVersionsOffset = typeof result.nextOffset === 'number'
                    ? result.nextOffset
                    : offset + result.versions.length;
                btn.hidden = !result.hasMore;
            }
        } catch {
            // Keep existing list on transient load failure.
        } finally {
            isLoadingVersions = false;
            setDirty();
        }
    }

    // Called by scratch/version.jsp when a version is deleted.
    window.scratchpadVersionChanged = scratchpadVersionChanged;

    carlosPage.start('scratch.editor', (form) => {
        scratchSaveUrl = form.dataset.saveUrl || '';
        showVersionUrl = form.dataset.showVersionUrl || '';
        listVersionsUrl = form.dataset.listVersionsUrl || '';
        window.addEventListener('resize', fixHeightOfTheText);
        window.addEventListener('beforeunload', (event) => {
            if (dirty || isSaving) {
                event.preventDefault();
                event.returnValue = '';
            }
        });
        window.addEventListener('carlos:scratchpad-version-changed', scratchpadVersionChanged);
        window.setInterval(autoSave, 30000);
        fixHeightOfTheText();
        lastSavedText = document.getElementById('thetext').value;
        setDirty();
    });

    carlosPage.on('click', {
        'scratch.save': () => checkScratch(),
        'scratch.loadMoreVersions': () => loadOlderVersions(),
        'scratch.openCurrent': () => openCurrentScratch()
    });

    carlosPage.on('change', {
        'scratch.showVersion': (select) => {
            const option = select.options[select.selectedIndex];
            showVersion(option ? option.value : '');
        }
    });

    carlosPage.on('input', {
        'scratch.dirty': () => setDirty()
    });

    carlosPage.on('paste', {
        'scratch.dirty': () => window.setTimeout(setDirty, 0)
    });
}());
