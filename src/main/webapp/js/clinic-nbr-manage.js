/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
(function () {
    'use strict';

    async function readCsrfToken() {
        if (window.csrfTokenReady) {
            try {
                await window.csrfTokenReady;
            } catch (_) {
                // Fall back to whatever token is currently populated in the hidden input.
            }
        }
        const tokenInput = document.querySelector('input[name="CSRF-TOKEN"]');
        return tokenInput ? tokenInput.value : '';
    }

    function setControlsDisabled(disabled) {
        const controls = document.querySelectorAll('#clinicNbrManageApp input[type="submit"]');
        controls.forEach(function (control) {
            control.disabled = disabled;
        });
    }

    function showFeedback(message, isError) {
        const box = document.getElementById('clinicNbrFeedback');
        if (!box) {
            return;
        }
        box.classList.remove('d-none', 'alert-danger', 'alert-success');
        box.classList.add(isError ? 'alert-danger' : 'alert-success');
        box.textContent = message;
    }

    function clearFeedback() {
        const box = document.getElementById('clinicNbrFeedback');
        if (!box) {
            return;
        }
        box.classList.add('d-none');
        box.textContent = '';
    }

    async function submitMutation(endpoint, params) {
        const csrfToken = await readCsrfToken();
        const body = new URLSearchParams(params);
        if (csrfToken) {
            body.set('CSRF-TOKEN', csrfToken);
        }
        const headers = {
            'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
            'Accept': 'application/json'
        };
        if (csrfToken) {
            headers['CSRF-TOKEN'] = csrfToken;
        }
        const response = await fetch(endpoint, {
            method: 'POST',
            credentials: 'same-origin',
            headers: headers,
            body: body.toString()
        });
        let payload = null;
        try {
            payload = await response.json();
        } catch (_) {
            payload = null;
        }
        if (!response.ok || !payload) {
            const errorMsg = (payload && payload.error) ? payload.error : 'Unable to complete the clinic NBR request.';
            throw new Error(errorMsg);
        }
        return payload;
    }

    function initClinicNbrManage() {
        const app = document.getElementById('clinicNbrManageApp');
        const removeForm = document.getElementById('clinicNbrRemoveForm');
        const addForm = document.getElementById('clinicNbrAddForm');
        const select = document.getElementById('xml_p_nbr');
        const valueInput = document.getElementById('nbr_value');
        const descInput = document.getElementById('nbr_string');

        if (!app || !removeForm || !addForm || !select || !valueInput || !descInput) {
            return;
        }

        const endpoint = app.dataset.endpoint || removeForm.getAttribute('action') || '';

        removeForm.addEventListener('submit', async function (event) {
            event.preventDefault();
            clearFeedback();
            const selectedId = select.value;
            if (!selectedId) {
                showFeedback('Please select a clinic NBR code to remove.', true);
                return;
            }
            setControlsDisabled(true);
            try {
                const payload = await submitMutation(endpoint, {
                    method: 'remove',
                    nbr: selectedId
                });
                if (payload.success === true) {
                    const targetId = String(payload.nbr);
                    Array.from(select.options).forEach(function (option) {
                        if (option.value === targetId) {
                            option.remove();
                        }
                    });
                    showFeedback('Removed selected clinic NBR code.', false);
                } else {
                    showFeedback(payload.error || 'Could not remove selected clinic NBR code.', true);
                }
            } catch (err) {
                showFeedback(err && err.message ? err.message : 'Unable to remove clinic NBR code.', true);
            } finally {
                setControlsDisabled(false);
            }
        });

        addForm.addEventListener('submit', async function (event) {
            event.preventDefault();
            clearFeedback();
            setControlsDisabled(true);
            try {
                const payload = await submitMutation(endpoint, {
                    method: 'add',
                    nbr: valueInput.value,
                    nbrDesc: descInput.value
                });
                if (payload.success === true) {
                    const option = document.createElement('option');
                    const optionId = String(payload.id);
                    const nbrText = payload.nbr != null ? String(payload.nbr) : '';
                    const descText = payload.nbrDesc != null ? String(payload.nbrDesc) : '';
                    option.value = optionId;
                    option.textContent = nbrText + ' | ' + descText;
                    select.appendChild(option);
                    select.value = optionId;
                    valueInput.value = '';
                    descInput.value = '';
                    showFeedback('Added new clinic NBR code.', false);
                } else {
                    showFeedback(payload.error || 'Could not add clinic NBR code.', true);
                }
            } catch (err) {
                showFeedback(err && err.message ? err.message : 'Unable to add clinic NBR code.', true);
            } finally {
                setControlsDisabled(false);
            }
        });
    }

    document.addEventListener('DOMContentLoaded', initClinicNbrManage);
}());
