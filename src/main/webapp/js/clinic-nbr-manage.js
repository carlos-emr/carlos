/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';

    async function readCsrfToken() {
        const input = document.querySelector('input[name="CSRF-TOKEN"]');
        if (input && input.value) {
            return input.value;
        }
        if (window.csrfTokenReady) {
            try {
                await window.csrfTokenReady;
            } catch (_) {
                // Fall through and inspect any existing input value.
            }
        }
        const refreshed = document.querySelector('input[name="CSRF-TOKEN"]');
        return refreshed && refreshed.value ? refreshed.value : '';
    }

    function setSubmitsDisabled(disabled) {
        document.querySelectorAll('input[type="submit"]').forEach((button) => {
            button.disabled = disabled;
        });
    }

    async function postAction(endpoint, payload) {
        const token = await readCsrfToken();
        const params = new URLSearchParams(payload);
        const headers = {
            'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
            'Accept': 'application/json',
        };
        if (token) {
            headers['CSRF-TOKEN'] = token;
            params.set('CSRF-TOKEN', token);
        }
        const response = await fetch(endpoint, {
            method: 'POST',
            credentials: 'same-origin',
            headers,
            body: params.toString(),
        });
        if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
        }
        return response.json();
    }

    function handleResponse(json, selectEl, valueInput, descInput) {
        if (!json || typeof json !== 'object') {
            alert('Unexpected response from server.');
            return;
        }
        if (json.method === 'remove') {
            if (json.success === true) {
                const targetValue = String(json.nbr);
                Array.from(selectEl.options).forEach((option) => {
                    if (option.value === targetValue) {
                        option.remove();
                    }
                });
            } else {
                alert(json.error || 'Remove failed.');
            }
            return;
        }
        if (json.method === 'add') {
            if (json.success === true) {
                const option = document.createElement('option');
                const newId = String(json.id);
                option.value = newId;
                option.textContent = `${json.nbr ?? ''} | ${json.nbrDesc ?? ''}`;
                selectEl.appendChild(option);
                selectEl.value = newId;
                valueInput.value = '';
                descInput.value = '';
            } else {
                alert(json.error || 'Add failed.');
            }
            return;
        }
        alert(`Unexpected response method "${String(json.method)}". Please contact your system administrator.`);
    }

    function init() {
        const app = document.getElementById('clinicNbrManageApp');
        const removeForm = document.getElementById('removeNbrForm');
        const addForm = document.getElementById('addNbrForm');
        const selectEl = document.getElementById('xml_p_nbr');
        const valueInput = document.getElementById('nbr_value');
        const descInput = document.getElementById('nbr_string');
        if (!app || !removeForm || !addForm || !selectEl || !valueInput || !descInput) {
            return;
        }
        const endpoint = app.dataset.endpoint || removeForm.action;

        removeForm.addEventListener('submit', async (event) => {
            event.preventDefault();
            setSubmitsDisabled(true);
            try {
                const json = await postAction(endpoint, {
                    method: 'remove',
                    nbr: selectEl.value,
                });
                handleResponse(json, selectEl, valueInput, descInput);
            } catch (_) {
                alert('Unable to remove clinic NBR code. Please try again.');
            } finally {
                setSubmitsDisabled(false);
            }
        });

        addForm.addEventListener('submit', async (event) => {
            event.preventDefault();
            setSubmitsDisabled(true);
            try {
                const json = await postAction(endpoint, {
                    method: 'add',
                    nbr: valueInput.value,
                    nbrDesc: descInput.value,
                });
                handleResponse(json, selectEl, valueInput, descInput);
            } catch (_) {
                alert('Unable to add clinic NBR code. Please try again.');
            } finally {
                setSubmitsDisabled(false);
            }
        });
    }

    document.addEventListener('DOMContentLoaded', init);
}());
