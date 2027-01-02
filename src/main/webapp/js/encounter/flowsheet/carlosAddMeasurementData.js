/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var settings = {
        readOnly: false,
        rowCount: 0,
        calendarCount: 0,
        unconfirmedMessage: ''
    };
    var infoIconUrl = '';

    function showErrors(errors) {
        var list = document.getElementById('errorList');
        if (!list) {
            return;
        }
        list.textContent = '';
        errors.forEach(function (message) {
            var li = document.createElement('li');
            li.textContent = message;
            list.appendChild(li);
        });
        var errorDiv = document.getElementById('errorDiv');
        if (errorDiv) {
            errorDiv.style.display = '';
        }
    }

    function doSubmit() {
        var form = document.getElementById('measurementForm');
        var button = document.getElementById('saveMeasurement');
        if (!form || !button || button.disabled) {
            return false;
        }
        var params = new URLSearchParams(new FormData(form));
        var csrfInput = form.querySelector('input[name="CSRF-TOKEN"]');
        var csrfToken = csrfInput ? csrfInput.value : '';
        if (!csrfToken) {
            showErrors([settings.unconfirmedMessage || 'The security token is unavailable. Reload this page and try again.']);
            return false;
        }
        if (!params.get('CSRF-TOKEN')) {
            params.set('CSRF-TOKEN', csrfToken);
        }
        var draft;
        try {
            var chart = window.opener && !window.opener.closed
                && (window.opener.beginMeasurementDraft ? window.opener : window.opener.opener);
            draft = chart && !chart.closed && chart.beginMeasurementDraft
                ? chart.beginMeasurementDraft(window, params) : null;
        } catch (error) {
            showErrors([error.message]);
            return false;
        }
        button.disabled = true;
        var url = form.action + '?ajax=true';
        var options = {
            method: 'POST',
            credentials: 'same-origin',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': csrfToken
            },
            body: params.toString()
        };
        (draft ? draft(url, options) : fetch(url, options)).then(async function (response) {
            var data = await response.json();
            if (data.errors && data.errors.length) {
                showErrors(data.errors);
                return;
            }
            if (!response.ok || data.submission !== params.get('carlosFormSubmission')
                    || String(data.demographicNo) !== params.get('demographicNo')
                    || typeof data.encounterText !== 'string') {
                throw new Error('Unconfirmed measurement save');
            }
            if (window.opener != null && window.opener.opener != null) {
                window.opener.opener.postMessage(data, window.location.origin);
            }
            if (window.opener != null && !window.opener.beginMeasurementDraft) {
                window.opener.location.reload();
            }
            window.close();
        }).catch(function () {
            showErrors([settings.unconfirmedMessage]);
        }).finally(function () {
            button.disabled = false;
        });
        return false;
    }

    function applyReadOnlyForm() {
        var form = document.getElementById('measurementForm');
        if (!form) {
            return;
        }
        // A saved reading opens read-only: Delete is its only action. Disable only visible data
        // controls so hidden inputs (including CSRF-TOKEN, deleteCheckbox, and demographicNo) submit.
        Array.from(form.elements).forEach(function (el) {
            var isDataControl = /^(input|select|textarea|button)$/i.test(el.tagName) && el.type !== 'hidden';
            if (isDataControl && el.id !== 'deleteButton') {
                el.disabled = true;
            }
        });
    }

    function setupCalendars() {
        if (settings.readOnly || typeof window.Calendar === 'undefined') {
            return;
        }
        for (var i = 0; i < settings.calendarCount; i++) {
            var btn = document.getElementById('date' + i);
            var field = document.getElementById('prevDate' + i);
            if (btn && field) {
                window.Calendar.setup({
                    inputField: 'prevDate' + i,
                    ifFormat: '%Y-%m-%d %H:%M',
                    showsTime: true,
                    button: 'date' + i,
                    singleClick: true,
                    step: 1
                });
            }
        }
    }

    function setupBmiAutoCalc() {
        var form = document.getElementById('measurementForm');
        if (!form) {
            return;
        }
        var wtEl = null;
        var htEl = null;
        var bmiEl = null;
        var isUnitsMetric = true;

        var inputTypes = form.querySelectorAll('[name^="inputType-"]');
        for (var i = 0; i < inputTypes.length; i++) {
            var val = inputTypes[i].value;
            var instrcEl = form.querySelector('[name="inputMInstrc-' + i + '"]');
            var instrc = instrcEl ? (instrcEl.value || '').toLowerCase() : '';
            if (val === 'WT') {
                wtEl = form.querySelector('[name="inputValue-' + i + '"]');
                if (instrc.indexOf('kg') === 0) {
                    isUnitsMetric = false;
                }
            }
            if (val === 'HT') {
                htEl = form.querySelector('[name="inputValue-' + i + '"]');
                if (instrc.indexOf('cm') === 0) {
                    isUnitsMetric = false;
                }
            }
            if (val === 'BMI') {
                bmiEl = form.querySelector('[name="inputValue-' + i + '"]');
            }
        }

        if (!wtEl || !htEl || !bmiEl || !isUnitsMetric) {
            return;
        }

        var banner = document.createElement('div');
        banner.className = 'bmi-autocalc-note';
        if (infoIconUrl) {
            var icon = document.createElement('img');
            icon.src = infoIconUrl;
            icon.alt = '';
            banner.appendChild(icon);
            banner.appendChild(document.createTextNode(' '));
        }
        var bold = document.createElement('b');
        bold.textContent = 'BMI';
        banner.appendChild(bold);
        banner.appendChild(document.createTextNode(' will auto calculate after you enter the weight and height.'));
        form.parentNode.insertBefore(banner, form);

        function calcBMI() {
            var w = wtEl.value;
            var h = htEl.value;
            if (w !== '' && h !== '' && !isNaN(w) && !isNaN(h) && Number(h) > 0) {
                bmiEl.value = (Number(w) / Math.pow(Number(h) / 100, 2)).toFixed(1);
            }
        }

        wtEl.addEventListener('keyup', calcBMI);
        wtEl.addEventListener('change', calcBMI);
        htEl.addEventListener('keyup', calcBMI);
        htEl.addEventListener('change', calcBMI);
    }

    function initPage(root) {
        if (root.dataset.settings) {
            try {
                settings = JSON.parse(root.dataset.settings);
            } catch (_error) {
                settings = {readOnly: false, rowCount: 0, calendarCount: 0, unconfirmedMessage: ''};
            }
        }
        infoIconUrl = root.dataset.infoIcon || '';

        var firstInput = document.getElementById('inputValue-0');
        if (firstInput) {
            firstInput.focus();
        }
        if (settings.readOnly) {
            applyReadOnlyForm();
        }
        setupCalendars();
        setupBmiAutoCalc();
    }

    carlosPage.start('addMeasurement.init', initPage);

    carlosPage.on('click', {
        'addMeasurement.save': function () {
            doSubmit();
        }
    });

    carlosPage.on('submit', {
        'addMeasurement.submit': function (_form, event) {
            event.preventDefault();
            doSubmit();
        }
    });

    carlosPage.on('change', {
        'addMeasurement.masterDateFill': function (control) {
            var v = control.value;
            for (var i = 0; i <= settings.rowCount; i++) {
                var target = document.getElementById('prevDate' + i);
                if (target) {
                    target.value = v;
                }
            }
        }
    });
}());
