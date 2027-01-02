/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
(function () {
    'use strict';

    // Capture the jQuery instance loaded right before this script, before an outer form loads plugins on its own copy.
    const localJQuery = window.jQuery;

    const measurementTypeMap = {
        WT: { name: 'Weight', instructions: 'in kg' },
        HT: { name: 'Height', instructions: 'in cm' },
        HEAD: { name: 'Head circumference', instructions: 'in cm' },
        HR: { name: 'Heart Rate', instructions: 'in BPMB' },
        BP: { name: 'Blood Pressure', instructions: '' }
    };

    // Value and observation date of the listed measurement the user picked, as the two boxes show them, or null.
    let pickedMeasurement = null;

    function readConfig() {
        const meta = document.getElementById('carlosMeasurementModalConfig');
        if (!meta || !meta.content) {
            return {
                contextPath: '',
                measurementByTypeUrl: '/encounter/MeasurementDataByType',
                measurementSaveUrl: '/encounter/MeasurementDataSave',
                labels: {}
            };
        }
        return JSON.parse(meta.content);
    }

    function label(config, key, fallback) {
        return config.labels && typeof config.labels[key] === 'string' ? config.labels[key] : fallback;
    }

    /**
     * Formats a Date as yyyy-MM-dd in the browser's local time zone. toISOString() is UTC and
     * yields tomorrow's date in the evening for clinics west of UTC (issue #4421).
     */
    function formatLocalIsoDate(date) {
        const pad = (value) => String(value).padStart(2, '0');
        return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate());
    }

    function displayDemographicMeasurements(elementId, measurementType, demographicNo, demographicDobString, appointmentNo) {
        pickedMeasurement = null;
        const config = readConfig();
        const byTypeUrl = config.measurementByTypeUrl
            + '?demographicNo=' + encodeURIComponent(demographicNo)
            + '&measurementType=' + encodeURIComponent(measurementType);

        localJQuery.ajax({
            type: 'POST',
            url: byTypeUrl,
            async: false,
            dataType: 'json',
            success: function (data) {
                const bodyContent = document.createElement('div');
                bodyContent.className = 'view-height-75-scroll';

                const header = document.createElement('h4');
                header.className = 'measurement-modal-header';
                header.textContent = measurementTypeMap[measurementType].name;
                bodyContent.appendChild(header);

                const inputDiv = document.createElement('div');
                inputDiv.appendChild(document.createTextNode(label(config, 'currentValue', 'Current Value:') + ' '));

                const currentValueInput = document.createElement('input');
                currentValueInput.type = 'text';
                currentValueInput.id = 'currentMeasurementValue';
                currentValueInput.value = document.getElementById(elementId).value;
                currentValueInput.addEventListener('input', function () {
                    resetInstructions(measurementType);
                });
                inputDiv.appendChild(currentValueInput);
                inputDiv.appendChild(document.createTextNode(' '));

                const instructionSpan = document.createElement('span');
                instructionSpan.id = 'measurementInstruction';
                instructionSpan.textContent = measurementTypeMap[measurementType].instructions;
                inputDiv.appendChild(instructionSpan);

                inputDiv.appendChild(document.createElement('br'));

                inputDiv.appendChild(document.createTextNode(label(config, 'observationDate', 'Observation Date:') + ' '));
                const obsDateInput = document.createElement('input');
                obsDateInput.type = 'date';
                obsDateInput.id = 'currentMeasurementObservationDate';
                obsDateInput.value = formatLocalIsoDate(new Date());
                inputDiv.appendChild(obsDateInput);

                bodyContent.appendChild(inputDiv);

                const refusalDiv = document.createElement('div');
                refusalDiv.id = 'measurementRefusal';
                refusalDiv.className = 'meas-refusal';
                refusalDiv.setAttribute('role', 'alert');
                bodyContent.appendChild(refusalDiv);

                if (data[-1] !== null && data[-1] !== 'No Results Found') {
                    localJQuery.each(data, function () {
                        const dateObserved = new Date(this.dateObserved?.time ?? this.dateObserved ?? NaN);
                        const hasObservationDate = !Number.isNaN(dateObserved.getTime());
                        const obsDate = this.dateObservedLocal || (hasObservationDate ? formatLocalIsoDate(dateObserved) : '');

                        let ageDisplay = '';
                        const age = window.completedAge(demographicDobString, obsDate);
                        if (age) {
                            ageDisplay = ' - ' + label(config, 'age', 'Age') + ': ';
                            if (age.days <= 7) {
                                ageDisplay += age.days + ' ' + label(config, 'daysOld', 'days old');
                            } else if (age.weeks <= 4) {
                                ageDisplay += age.weeks + ' ' + label(config, 'weeksOld', 'weeks old');
                            } else if (age.months <= 12) {
                                ageDisplay += age.months + ' ' + label(config, 'monthsOld', 'months old');
                            } else {
                                ageDisplay += age.years + ' ' + label(config, 'yearsOld', 'years old');
                            }
                        }

                        const dataField = this.dataField;
                        const measuringInstruction = this.measuringInstruction;

                        const anchor = document.createElement('a');
                        anchor.href = '#';
                        anchor.addEventListener('click', function (e) {
                            e.preventDefault();
                            setDemographicMeasurementModalValues(dataField, measuringInstruction, obsDate);
                        });

                        const para = document.createElement('p');
                        para.textContent = dataField + ' ' + measuringInstruction
                            + (hasObservationDate ? ' (' + obsDate + ageDisplay + ')' : '');
                        anchor.appendChild(para);
                        bodyContent.appendChild(anchor);
                    });
                }

                showMeasurementDialog(bodyContent, config, function (save) {
                    if (save === null) {
                        return;
                    }
                    let refusals = [];
                    const alreadyStored = pickedMeasurement !== null
                        && currentValueInput.value === pickedMeasurement.value
                        && obsDateInput.value === pickedMeasurement.dateObserved;
                    let accepted = !save || alreadyStored;
                    if (save && !alreadyStored) {
                        const saveUrl = config.measurementSaveUrl
                            + '?demographicNo=' + encodeURIComponent(demographicNo)
                            + '&appointmentNo=' + encodeURIComponent(appointmentNo)
                            + '&type=' + encodeURIComponent(measurementType);
                        localJQuery.ajax({
                            type: 'POST',
                            url: saveUrl,
                            data: {
                                value: currentValueInput.value,
                                instruction: instructionSpan.textContent,
                                dateObserved: obsDateInput.value
                            },
                            dataType: 'json',
                            async: false,
                            success: function (result) {
                                if (result && result.success) {
                                    accepted = true;
                                    showMeasurementToast(label(config, 'savedSuccessfully', 'Successfully saved measurement!'), 'success');
                                } else if (result && result.errors && result.errors.length) {
                                    refusals = result.errors;
                                } else {
                                    showMeasurementToast(label(config, 'saveFailed', 'Failed to save measurement'), 'error');
                                }
                            },
                            error: function (xhr) {
                                const errors = xhr?.responseJSON?.errors;
                                if (xhr?.status === 400 && Array.isArray(errors) && errors.length) {
                                    refusals = errors;
                                } else {
                                    showMeasurementToast(label(config, 'saveFailed', 'Failed to save measurement'), 'error');
                                }
                            }
                        });
                    }
                    if (accepted) {
                        const target = document.getElementById(elementId);
                        if (target.value !== currentValueInput.value) {
                            target.value = currentValueInput.value;
                            target.dispatchEvent(new Event('change', { bubbles: true }));
                        }
                    }
                    while (refusalDiv.firstChild) {
                        refusalDiv.removeChild(refusalDiv.firstChild);
                    }
                    refusals.forEach(function (reason) {
                        const line = document.createElement('div');
                        line.textContent = reason;
                        refusalDiv.appendChild(line);
                    });
                    return refusals.length === 0;
                });
            }
        });
    }

    function setDemographicMeasurementModalValues(currentMeasurementValue, measurementInstruction, currentMeasurementObservationDate) {
        const currentMeasurementValueElement = document.getElementById('currentMeasurementValue');
        const measurementInstructionElement = document.getElementById('measurementInstruction');
        const currentMeasurementObservationDateElement = document.getElementById('currentMeasurementObservationDate');
        currentMeasurementValueElement.value = currentMeasurementValue;
        measurementInstructionElement.textContent = measurementInstruction;
        currentMeasurementObservationDateElement.value = currentMeasurementObservationDate;
        pickedMeasurement = {
            value: currentMeasurementValueElement.value,
            dateObserved: currentMeasurementObservationDateElement.value
        };
    }

    function resetInstructions(measurementType) {
        const measurementInstructionElement = document.getElementById('measurementInstruction');
        measurementInstructionElement.textContent = measurementTypeMap[measurementType].instructions;
    }

    function showMeasurementDialog(bodyNode, config, callback) {
        const overlay = document.createElement('div');
        overlay.className = 'meas-dialog-overlay';

        const dialog = document.createElement('div');
        dialog.className = 'meas-dialog';

        const bodyDiv = document.createElement('div');
        bodyDiv.className = 'meas-dialog-body';
        bodyDiv.appendChild(bodyNode);

        const footer = document.createElement('div');
        footer.className = 'meas-dialog-footer';

        const cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'meas-btn-cancel';
        cancelBtn.textContent = label(config, 'okay', 'Okay');

        const saveBtn = document.createElement('button');
        saveBtn.type = 'button';
        saveBtn.className = 'meas-btn-save';
        saveBtn.textContent = label(config, 'save', 'Save');

        footer.appendChild(cancelBtn);
        footer.appendChild(saveBtn);
        dialog.appendChild(bodyDiv);
        dialog.appendChild(footer);
        overlay.appendChild(dialog);
        document.body.appendChild(overlay);

        dialog.setAttribute('tabindex', '-1');
        dialog.focus();

        function close(result) {
            if (callback && callback(result) === false) {
                return;
            }
            document.removeEventListener('keydown', keyHandler);
            document.body.removeChild(overlay);
        }

        function keyHandler(e) {
            if (e.key === 'Escape' || e.keyCode === 27) {
                close(null);
            }
        }
        document.addEventListener('keydown', keyHandler);

        overlay.addEventListener('click', function (e) {
            if (e.target === overlay) {
                close(null);
            }
        });

        saveBtn.addEventListener('click', function () {
            close(true);
        });
        cancelBtn.addEventListener('click', function () {
            close(false);
        });
    }

    function showMeasurementToast(message, type) {
        const toast = document.createElement('div');
        toast.className = 'meas-toast meas-toast-' + type;
        toast.textContent = message;
        document.body.appendChild(toast);
        requestAnimationFrame(function () {
            toast.classList.add('meas-toast-visible');
        });
        setTimeout(function () {
            toast.classList.remove('meas-toast-visible');
            setTimeout(function () {
                document.body.removeChild(toast);
            }, 300);
        }, 3000);
    }

    window.displayDemographicMeasurements = displayDemographicMeasurements;
    window.setDemographicMeasurementModalValues = setDemographicMeasurementModalValues;
    window.resetInstructions = resetInstructions;
    window.showMeasurementDialog = showMeasurementDialog;
    window.showMeasurementToast = showMeasurementToast;
}());
