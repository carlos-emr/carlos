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
 * Modifications by CARLOS Contributors, 2026: derived from encounter/oscarMeasurements/Measurements.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Set by encounter.js and newCaseManagementView.js when the parent chart changes.
    window.parentChanged = false;

    // One Submit saves once (issues #4410, #4225): a second Submit while a save is out is ignored;
    // the button comes back after validation errors or a failure so a retry is not suppressed.
    let measurementSaveInFlight = false;
    let settings = { parentChangedMessage: '', unconfirmedMeasurement: '' };

    function setMeasurementSaving(saving) {
        measurementSaveInFlight = saving;
        const submit = document.getElementById('measurementSubmit');
        if (submit) {
            submit.disabled = saving;
        }
    }

    function showErrors(messages) {
        const errorsList = document.getElementById('errors_list');
        const errorDiv = document.getElementById('errorDiv');
        if (!errorsList || !errorDiv) return;
        errorsList.textContent = '';
        for (let i = 0; i < messages.length; i++) {
            const li = document.createElement('li');
            li.textContent = messages[i];
            errorsList.appendChild(li);
        }
        errorDiv.style.display = 'block';
        errorDiv.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    function check() {
        if (measurementSaveInFlight) {
            return;
        }
        if (window.parentChanged && !window.confirm(settings.parentChangedMessage)) {
            return;
        }

        const form = document.getElementById('theForm');
        if (!form) return;

        // Convert form data to URL-encoded string
        const formData = new FormData(form);
        const urlParams = new URLSearchParams(formData);
        const csrfEl = form.querySelector('input[name="CSRF-TOKEN"]');
        const csrfToken = csrfEl ? csrfEl.value : '';
        if (!csrfToken) {
            showErrors(['The security token is unavailable. Reload this page and try again.']);
            return;
        }
        if (!urlParams.get('CSRF-TOKEN')) {
            urlParams.set('CSRF-TOKEN', csrfToken);
        }
        const openerWindow = carlosPage.opener();
        let draft;
        try {
            draft = openerWindow && openerWindow.beginMeasurementDraft
                ? openerWindow.beginMeasurementDraft(window, urlParams) : null;
        } catch (error) {
            window.alert(error.message);
            return;
        }
        setMeasurementSaving(true);
        const saveUrl = form.action + '?ajax=true';
        const options = {
            method: 'POST',
            credentials: 'same-origin',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'CSRF-TOKEN': csrfToken,
                'X-Requested-With': 'XMLHttpRequest'
            },
            body: urlParams.toString()
        };
        const result = draft ? draft(saveUrl, options) : fetch(saveUrl, options);
        result
            .then((response) => {
                if (!response.ok) {
                    return response.json().then((data) => {
                        if (data && Array.isArray(data.errors) && data.errors.length) return data;
                        throw new Error('Measurement submission failed');
                    });
                }
                return response.json();
            })
            .then((data) => {
                if (data.errors && data.errors.length > 0) {
                    setMeasurementSaving(false);
                    showErrors(data.errors);
                } else {
                    if (data.submission !== urlParams.get('carlosFormSubmission')
                            || String(data.demographicNo) !== urlParams.get('demographicNo')
                            || typeof data.encounterText !== 'string') {
                        throw new Error('Unconfirmed measurement save');
                    }
                    const target = carlosPage.opener();
                    if (target) {
                        target.postMessage(data, window.location.origin);
                    }
                    window.close();
                }
            })
            .catch((error) => {
                setMeasurementSaving(false);
                console.error('Error submitting form:', error);
                showErrors([settings.unconfirmedMeasurement]);
            });
    }

    function wtEnglish2Metric(obj) {
        const weight = parseFloat(obj.value);
        if (Number.isNaN(weight)) return;
        const weightM = Math.round(weight * 0.4536 * 10) / 10;
        if (window.confirm('Are you sure you want to change ' + weight + ' pounds to ' + weightM + 'kg?')) {
            obj.value = weightM;
        }
    }

    function htEnglish2Metric(obj) {
        // Allow conversion of inputs like 5', 5'0", 5'0, or 60" to cm
        const val = obj.value.trim();
        const tickIdx = val.indexOf("'");
        const quotIdx = val.indexOf('"');
        if (tickIdx <= 0 && quotIdx <= 0) return;
        let feet = 0;
        if (tickIdx > 0) feet = parseFloat(val.substring(0, tickIdx));
        let inchStr = val;
        if (tickIdx > 0) inchStr = val.substring(tickIdx + 1);
        if (inchStr.endsWith('"')) {
            inchStr = inchStr.substring(0, inchStr.length - 1);
        }
        const inch = parseFloat(inchStr) || 0;
        if (Number.isNaN(feet)) return;
        const heightM = Math.round((feet * 30.48 + inch * 2.54) * 10) / 10;
        if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + heightM + 'cm?')) {
            obj.value = heightM;
        }
    }

    // Waist is stored in cm. A double click treats the typed value as inches, with or without
    // an inch mark (34 or 34"), and converts it once the user confirms, as WT does for pounds.
    function waistEnglish2Metric(obj) {
        let val = obj.value.trim();
        if (val.endsWith('"')) {
            val = val.substring(0, val.length - 1).trim();
        }
        const inch = parsePositiveMeasurement(val);
        if (inch === null) return;
        const waistM = Math.round(inch * 2.54 * 10) / 10;
        if (window.confirm('Are you sure you want to change ' + inch + ' inch(es) to ' + waistM + 'cm?')) {
            obj.value = waistM;
        }
    }

    // A value a calculated measurement may use: a plain positive decimal and nothing else.
    // parseFloat would accept "80 cm" or 5'5" and let the unit or the feet mark into a division.
    function parsePositiveMeasurement(text) {
        const value = String(text == null ? '' : text).trim();
        if (!/^(\d+\.?\d*|\.\d+)$/.test(value)) return null;
        const number = Number(value);
        return Number.isFinite(number) && number > 0 ? number : null;
    }

    // The row of a clinic-added measurement type, matched without regard to case: type codes
    // compare case-insensitively in the database, and Add Measurement Type stores them
    // upper-cased, so a type entered as WHtR is rendered as row-WHTR.
    function measurementRowAnyCase(type) {
        return document.querySelector('tr[id="row-' + type + '" i]');
    }

    // The value input of a measurement row (its third cell), or null when the group has no such row.
    function measurementValueInput(row) {
        return row?.querySelectorAll('td')[2]?.querySelector('input') || null;
    }

    function calcBMI(w, h) {
        const weight = parseFloat(w);
        const height = parseFloat(h);
        if (!Number.isNaN(weight) && !Number.isNaN(height) && height > 0) {
            const bmi = (weight / Math.pow(height / 100, 2)).toFixed(1);
            const bmiInput = measurementValueInput(document.getElementById('row-BMI'));
            if (bmiInput) {
                bmiInput.value = bmi;
                bmiInput.style.backgroundColor = '#d9e6f2';
            }
        }
    }

    // Waist-to-height ratio: waist (cm) / height (cm), to two decimals. When either input stops
    // being a usable number, a ratio this page wrote is cleared, so Submit cannot save a WHtR for
    // values the form no longer holds; a WHtR the user typed in is left as it is.
    function calcWHtR(wais, h) {
        const whtrInput = measurementValueInput(measurementRowAnyCase('WHtR'));
        if (!whtrInput) return;

        const waist = parsePositiveMeasurement(wais);
        const height = parsePositiveMeasurement(h);
        if (waist === null || height === null) {
            if (whtrInput.dataset.calculatedValue !== undefined
                    && whtrInput.value === whtrInput.dataset.calculatedValue) {
                whtrInput.value = '';
                whtrInput.style.backgroundColor = '';
            }
            delete whtrInput.dataset.calculatedValue;
            return;
        }

        const ratio = (waist / height).toFixed(2);
        whtrInput.value = ratio;
        whtrInput.dataset.calculatedValue = ratio;
        whtrInput.style.backgroundColor = '#d9e6f2';
    }

    function initMeasurements(form) {
        window.focus();
        if (form.dataset.settings) {
            settings = JSON.parse(form.dataset.settings);
        }

        const dsContainer = form.querySelector('[data-ds-html]');
        if (dsContainer) {
            if (dsContainer.dataset.dsHtml) {
                dsContainer.innerHTML = carlosPage.clean(dsContainer.dataset.dsHtml);
            }
            dsContainer.removeAttribute('data-ds-html');
        }

        const rowWT = document.getElementById('row-WT');
        const rowHT = document.getElementById('row-HT');
        const rowWAIS = document.getElementById('row-WAIS');
        const rowWHtR = measurementRowAnyCase('WHtR');
        const rowBMI = document.getElementById('row-BMI');

        if (rowWT) {
            const wtInput = measurementValueInput(rowWT);
            if (wtInput) {
                wtInput.title = 'Double click to convert lb to kg';
                wtInput.style.backgroundColor = '#d9e6f2';
                wtInput.addEventListener('dblclick', function () {
                    wtEnglish2Metric(this);
                });
            }
        }

        if (rowHT) {
            const htInput = measurementValueInput(rowHT);
            if (htInput) {
                htInput.title = "Double click to convert feet and inches (5'2\") to cm";
                htInput.style.backgroundColor = '#d9e6f2';
                htInput.addEventListener('dblclick', function () {
                    htEnglish2Metric(this);
                });
            }
        }

        if (rowWAIS) {
            const waisInput = measurementValueInput(rowWAIS);
            if (waisInput) {
                waisInput.title = 'Double click to convert inches to cm';
                waisInput.style.backgroundColor = '#d9e6f2';
                waisInput.addEventListener('dblclick', function () {
                    waistEnglish2Metric(this);
                });
            }
        }

        if (rowWT && rowHT && rowBMI) {
            const wtInput = measurementValueInput(rowWT);
            const htInput = measurementValueInput(rowHT);
            if (wtInput && htInput) {
                wtInput.addEventListener('blur', function () {
                    calcBMI(this.value, htInput.value);
                });
                htInput.addEventListener('blur', function () {
                    calcBMI(wtInput.value, this.value);
                });
            }
        }

        // WHtR is calculated only where the clinic has added a measurement type coded WHtR (in
        // any case) to the group alongside HT and WAIS; CARLOS does not ship that type.
        if (rowWAIS && rowHT && rowWHtR) {
            const waisInput = measurementValueInput(rowWAIS);
            const htInput = measurementValueInput(rowHT);
            const whtrInput = measurementValueInput(rowWHtR);
            if (waisInput && htInput && whtrInput) {
                const updateWHtR = function () {
                    calcWHtR(waisInput.value, htInput.value);
                };
                // Typing in WHtR makes the value the user's own, even when it matches the last
                // calculation; a value set by script fires no input event.
                whtrInput.addEventListener('input', function () {
                    delete whtrInput.dataset.calculatedValue;
                });
                // The dblclick listeners run after the unit conversions registered above, so a
                // value converted to cm is used at once rather than on the next blur.
                [waisInput, htInput].forEach((input) => {
                    input.addEventListener('blur', updateWHtR);
                    input.addEventListener('dblclick', updateWHtR);
                });
            }
        }

        // Set today's date for all date fields: the clinic's day, read from the browser's own clock.
        // toJSON() gave the UTC date, so from late afternoon in British Columbia (evening in Ontario)
        // every measurement was pre-dated tomorrow (#6946).
        const now = new Date();
        const today = now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0')
            + '-' + String(now.getDate()).padStart(2, '0');
        document.querySelectorAll('[id^="date-"]').forEach((elem) => {
            elem.value = today;
            if (window.Calendar && typeof window.Calendar.setup === 'function') {
                window.Calendar.setup({
                    inputField: elem.id,
                    ifFormat: '%Y-%m-%d',
                    button: elem.id
                });
            }
        });
    }

    carlosPage.start('measurements.entry', initMeasurements);

    carlosPage.on('click', {
        'measurements.submit': () => check(),
        'measurements.popup': (control, event) => {
            event.preventDefault();
            const url = control.dataset.popupUrl || control.href;
            if (url) {
                window.popupPage(Number(control.dataset.popupHeight), Number(control.dataset.popupWidth), url);
            }
        }
    });
}());
