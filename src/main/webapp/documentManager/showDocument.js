/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */
function popupPatient(height, width, url, windowName, docId) {
    d = document.getElementById('demofind' + docId).value; //demog  //attachedDemoNo
    urlNew = url + encodeURIComponent(d);

    return popup2(height, width, 0, 0, urlNew, windowName);
}

function popupPatientTicklerPlus(height, width, url, windowName, docId) {
    d = document.getElementById('demofind' + docId).value; //demog  //attachedDemoNo
    n = document.getElementById('demofindName' + docId).value;
    urlNew = url + "method=edit&tickler.demographic_webName=" + encodeURIComponent(n) + "&tickler.demographicNo=" + encodeURIComponent(d) + "&docType=DOC&docId=" + encodeURIComponent(docId);

    return popup2(height, width, 0, 0, urlNew, windowName);
}

function popupPatientTickler(height, width, url, windowName, docId) {
    d = document.getElementById('demofind' + docId).value; //demog  //attachedDemoNo
    n = document.getElementById('demofindName' + docId).value;
    urlNew = url + "demographic_no=" + encodeURIComponent(d) + "&name=" + encodeURIComponent(n) + "&chart_no=&bFirstDisp=false&messageID=null&docType=DOC&docId=" + encodeURIComponent(docId);
    return popup2(height, width, 0, 0, urlNew, windowName);
}

/**
 * Sets up auto-completion for a demographic search input field.
 *
 * This function initializes event listeners on the input element to fetch and display demographic options based on user input.
 * It manages the state of related UI elements, handles the fetch request to retrieve data, and updates the dropdown with results.
 * It also ensures that selections enable relevant buttons and clears previous selections when necessary.
 *
 * @param docId - The identifier for the document context.
 * @param contextPath - The base path for the API endpoint to fetch demographic data.
 */
function setupDemoAutoCompletion(docId, contextPath) {
    const input = document.getElementById('autocompletedemo' + docId);
    const choices = document.getElementById('autocomplete_choices' + docId);
    if (!input || !choices) return;

    const form = input.form;
    const target = form.elements.demog;
    const filedPatient = form.elements.filedPatient?.value === '0' ? null : form.elements.filedPatient;
    const changePatient = input.closest('details');
    const activeOnly = document.getElementById('activeOnly' + docId);
    // Filed chart links always use the persisted owner. Only the metadata POST uses the pending selection.
    const buttonPrefixes = filedPatient ? ['save', 'saveNext']
        : ['save', 'saveNext', 'msgBtn_', 'mainTickler_', 'mainEchart_', 'mainMaster_', 'mainApptHistory_'];
    const buttons = buttonPrefixes.map(prefix => document.getElementById(prefix + docId)).filter(Boolean);
    const initialDisabled = buttons.map(button => button.disabled);
    const providers = document.getElementById('providerList' + docId);
    let search = null;
    input.setAttribute('autocomplete', 'off');

    function hideChoices() {
        choices.replaceChildren();
        choices.style.display = 'none';
    }

    function setSelectionReady(ready) {
        if (['pending', 'uncertain', 'queuePending', 'queueUncertain'].includes(form.dataset.documentMutationState)) return;
        buttons.forEach((button, i) => { button.disabled = !ready || Boolean(filedPatient && initialDisabled[i]); });
    }

    if (filedPatient && changePatient) {
        changePatient.addEventListener('toggle', function () {
            if (changePatient.open) return;
            if (search) search.abort();
            hideChoices();
            input.value = '';
            target.value = filedPatient.value;
            setSelectionReady(true);
        });
    }

    input.addEventListener('input', async function () {
        if (search) search.abort();
        hideChoices();
        target.value = '';
        if (!filedPatient) form.elements.demofindName.value = '';
        // The MRP on the list belongs to the patient who is no longer chosen; providers picked by hand stay.
        providers?.querySelectorAll('[data-mrp]').forEach(line => line.remove());
        setSelectionReady(false);
        const term = input.value.trim();
        if (term.length < 2) return;
        const request = new AbortController();
        search = request;
        try {
            const response = await fetch(contextPath + '/demographic/SearchDemographic', {
                method: 'POST',
                headers: {'X-Requested-With': 'XMLHttpRequest', 'CSRF-TOKEN': getCsrfToken()},
                body: new URLSearchParams({jqueryJSON: 'true', activeOnly: String(!activeOnly || activeOnly.checked), term}),
                credentials: 'same-origin',
                signal: request.signal
            });
            if (!response.ok) throw new Error('Patient search returned HTTP ' + response.status);
            const items = await response.json();
            if (request.signal.aborted || document.activeElement !== input) return;
            for (const patient of items) {
                const item = document.createElement('div');
                item.className = 'ac-item';
                item.textContent = patient.label;
                item.addEventListener('mousedown', function (event) {
                    event.preventDefault();
                    input.value = patient.label;
                    target.value = patient.value;
                    if (!filedPatient) {
                        form.elements.demofindName.value = patient.formattedName;
                        if (patient.providerNo != null && patient.providerNo !== '' && patient.providerNo !== 'null') {
                            addDocToList(patient.providerNo, patient.provider + ' (MRP)', docId);
                            if (providers) providers.lastElementChild.dataset.mrp = 'true';
                        }
                    }
                    setSelectionReady(true);
                    hideChoices();
                });
                choices.appendChild(item);
            }
            if (items.length) choices.style.display = 'block';
        } catch (error) {
            if (!request.signal.aborted) console.error('Patient search failed:', error);
        }
    });
    input.addEventListener('blur', hideChoices);
}
