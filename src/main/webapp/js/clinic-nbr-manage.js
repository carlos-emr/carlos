/* Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
(function () {
    'use strict';

    function setSubmitButtonsDisabled(disabled) {
        var buttons = document.querySelectorAll('input[type="submit"]');
        for (var i = 0; i < buttons.length; i++) {
            buttons[i].disabled = disabled;
        }
    }

    function readCsrfToken(params, contextPath) {
        if (typeof window.carlosEnsureCsrfParam === 'function') {
            return window.carlosEnsureCsrfParam(params, contextPath);
        }
        var tokenInput = document.querySelector('input[name="CSRF-TOKEN"]');
        if (tokenInput && tokenInput.value) {
            params.set('CSRF-TOKEN', tokenInput.value);
        }
        return Promise.resolve(params);
    }

    async function postAction(endpoint, contextPath, params) {
        setSubmitButtonsDisabled(true);
        try {
            await readCsrfToken(params, contextPath);
            var headers = {
                'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8'
            };
            var token = params.get('CSRF-TOKEN');
            if (token) {
                headers['CSRF-TOKEN'] = token;
            }
            var response = await fetch(endpoint, {
                method: 'POST',
                credentials: 'same-origin',
                headers: headers,
                body: params.toString()
            });
            if (!response.ok) {
                throw new Error('Request failed with HTTP ' + response.status);
            }
            var json = await response.json();
            handleResponse(json);
        } catch (err) {
            window.alert(err && err.message ? err.message : 'Unable to complete clinic NBR update.');
        } finally {
            setSubmitButtonsDisabled(false);
        }
    }

    function handleResponse(json) {
        var select = document.getElementById('xml_p_nbr');
        if (!json) {
            return;
        }
        if (json.method === 'remove') {
            if (json.success === true && select) {
                var targetValue = String(json.nbr);
                for (var i = select.options.length - 1; i >= 0; i--) {
                    if (select.options[i].value === targetValue) {
                        select.remove(i);
                    }
                }
            } else {
                window.alert(json.error || 'Remove failure.');
            }
        } else if (json.method === 'add') {
            if (json.success === true && select) {
                var option = document.createElement('option');
                option.value = String(json.id);
                option.textContent = json.nbr + ' | ' + json.nbrDesc;
                select.appendChild(option);
                var valInput = document.getElementById('nbr_value');
                var descInput = document.getElementById('nbr_string');
                if (valInput) {
                    valInput.value = '';
                }
                if (descInput) {
                    descInput.value = '';
                }
                select.value = String(json.id);
            } else {
                window.alert(json.error || 'Add failure.');
            }
        } else {
            window.alert('Error unknown method ' + json.method + ' please contact an administrator');
        }
    }

    function init() {
        var root = document.getElementById('clinicNbrManageRoot');
        if (!root) {
            return;
        }
        var endpoint = root.dataset.endpoint || '';
        var contextPath = root.dataset.contextPath || '';
        var removeForm = document.getElementById('clinicNbrRemoveForm');
        var addForm = document.getElementById('clinicNbrAddForm');

        if (removeForm) {
            removeForm.addEventListener('submit', function (event) {
                event.preventDefault();
                var select = document.getElementById('xml_p_nbr');
                var params = new URLSearchParams();
                params.set('method', 'remove');
                params.set('nbr', select ? select.value : '');
                postAction(endpoint, contextPath, params);
            });
        }

        if (addForm) {
            addForm.addEventListener('submit', function (event) {
                event.preventDefault();
                var valInput = document.getElementById('nbr_value');
                var descInput = document.getElementById('nbr_string');
                var params = new URLSearchParams();
                params.set('method', 'add');
                params.set('nbr', valInput ? valInput.value : '');
                params.set('nbrDesc', descInput ? descInput.value : '');
                postAction(endpoint, contextPath, params);
            });
        }
    }

    document.addEventListener('DOMContentLoaded', init);
}());
