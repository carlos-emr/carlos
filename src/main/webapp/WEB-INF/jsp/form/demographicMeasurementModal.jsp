<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Purpose: Share a measurement dialog between clinical forms.
    Features: Read existing measurements, save new values, or import a selection into the calling field.
    Parameters: The caller supplies elementId, measurementType, demographicNo, date of birth and appointmentNo.
    @since 2026-07-07
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (French "Date d'observation"),
     which ended the string, so the script failed to parse in that language. --%>
<fmt:message key="form.measurement.observationDate" var="measurementObservationDateLabel"/>
<script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js" type="text/javascript"></script>

<style type="text/css">
    .view-height-75-scroll {
        max-height: 75vh;
        overflow-y: auto;
    }

    .measurement-modal-header {
        text-align: center;
        margin: 0;
    }

    .meas-dialog-overlay {
        position: fixed;
        inset: 0;
        background: rgba(0,0,0,0.3);
        z-index: 10000;
        display: flex;
        align-items: center;
        justify-content: center;
    }
    .meas-dialog {
        background: #fff;
        border-radius: 6px;
        box-shadow: 0 4px 20px rgba(0,0,0,0.3);
        max-width: 600px;
        width: 90%;
        max-height: 90vh;
        display: flex;
        flex-direction: column;
    }
    .meas-dialog-body {
        padding: 20px;
        overflow-y: auto;
    }
    .meas-dialog-footer {
        padding: 10px 20px;
        text-align: right;
        border-top: 1px solid #ddd;
    }
    .meas-dialog-footer button {
        margin-left: 8px;
        padding: 6px 18px;
        border: 1px solid #ccc;
        border-radius: 4px;
        cursor: pointer;
        font-size: 14px;
    }
    .meas-dialog-footer .meas-btn-save {
        background: #337ab7;
        color: #fff;
        border-color: #337ab7;
    }
    .meas-refusal { color: #a94442; }
    .meas-toast {
        position: fixed;
        bottom: 20px;
        right: 20px;
        padding: 12px 20px;
        border-radius: 4px;
        color: #fff;
        font-size: 14px;
        z-index: 10001;
        opacity: 0;
        transition: opacity 0.3s;
    }
    .meas-toast-success { background: #5cb85c; }
    .meas-toast-error { background: #d9534f; }
    .meas-toast-visible { opacity: 1; }
</style>
<script>
    // Local jQuery reference for ajax calls in this modal
    let local_jQuery = jQuery;

    // Map of measurementTypes to corresponding name and default instructions
    let measurementTypeMap = {
        'WT': {'name': 'Weight', 'instructions': 'in kg'},
        'HT': {'name': 'Height', 'instructions': 'in cm'},
        'HEAD': {'name': 'Head circumference', 'instructions': 'in cm'},
        'HR': {'name': 'Heart Rate', 'instructions': 'in BPMB'},
        'BP': {'name': 'Blood Pressure', 'instructions': ''}
    };
    // Value and observation date of the listed measurement the user picked, as the two boxes show them, or null.
    let pickedMeasurement = null;

    /**
     * Formats a Date as yyyy-MM-dd in the browser's local time zone. toISOString() is UTC and
     * yields tomorrow's date in the evening for clinics west of UTC (issue #4421).
     */
    function formatLocalIsoDate(date) {
        const pad = value => String(value).padStart(2, '0');
        return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate());
    }

    /**
     * This function will retrieve specific demographic measurement data and display it in a modal for the user to select and import into the desired form field
     *
     * @param elementId - The ID of the input element on the form that the measurement value will be inserted into
     * @param measurementType - The type of measurement that will be retrieved (height, weight, etc.)
     * @param measurementUnits - The birth date of the selected patient
     * @param demographicNo - The demographic number of the selected patient
     * @param demographicDobString - The birth date of the selected patient
     * @param appointmentNo - The appointment the form is created on
     */
    function displayDemographicMeasurements(elementId, measurementType, demographicNo, demographicDobString, appointmentNo) {
        pickedMeasurement = null;
        let demographicDob = new Date(demographicDobString);

        local_jQuery.ajax({
            type: 'POST',
            url: '<%=request.getContextPath()%>/encounter/MeasurementData?action=getMeasurementsByType&demographicNo=' + demographicNo + '&measurementType=' + measurementType,
            async: false,
            dataType: 'json',
            success: function (data) {
                // Build modal content using DOM APIs instead of HTML string concatenation to prevent XSS
                let bodyContent = document.createElement('div');
                bodyContent.className = 'view-height-75-scroll';

                // Header
                let header = document.createElement('h4');
                header.className = 'measurement-modal-header';
                header.textContent = measurementTypeMap[measurementType].name;
                bodyContent.appendChild(header);

                // Input area
                let inputDiv = document.createElement('div');
                inputDiv.appendChild(document.createTextNode('<fmt:message key="form.measurement.currentValue"/> '));

                let currentValueInput = document.createElement('input');
                currentValueInput.type = 'text';
                currentValueInput.id = 'currentMeasurementValue';
                currentValueInput.value = document.getElementById(elementId).value;
                currentValueInput.addEventListener('input', function () { resetInstructions(measurementType); });
                inputDiv.appendChild(currentValueInput);
                inputDiv.appendChild(document.createTextNode(' '));

                let instructionSpan = document.createElement('span');
                instructionSpan.id = 'measurementInstruction';
                instructionSpan.textContent = measurementTypeMap[measurementType].instructions;
                inputDiv.appendChild(instructionSpan);

                inputDiv.appendChild(document.createElement('br'));

                inputDiv.appendChild(document.createTextNode('${carlos:forJavaScript(measurementObservationDateLabel)} '));
                let obsDateInput = document.createElement('input');
                obsDateInput.type = 'date';
                obsDateInput.id = 'currentMeasurementObservationDate';
                obsDateInput.value = formatLocalIsoDate(new Date());
                inputDiv.appendChild(obsDateInput);

                bodyContent.appendChild(inputDiv);

                // Why the server refused the last Save. The dialog then stays open for a correction.
                let refusalDiv = document.createElement('div');
                refusalDiv.id = 'measurementRefusal';
                refusalDiv.className = 'meas-refusal';
                refusalDiv.setAttribute('role', 'alert');
                bodyContent.appendChild(refusalDiv);

                if (data[-1] !== null && data[-1] !== "No Results Found") {
                    local_jQuery.each(data, function () {
                        // At the beginning of each iteration, the patients age in days, weeks, months and years at the date of observation will be calculated, and displayed based on what the result is
                        let ageDisplay = '<fmt:message key="form.measurement.age"/>: ';
                        // Jackson returns epoch milliseconds; older endpoints used a nested time value.
                        let dateObserved = new Date(this.dateObserved?.time ?? this.dateObserved ?? NaN);
                        let hasObservationDate = !Number.isNaN(dateObserved.getTime());
                        let ageDays = Math.floor((dateObserved.getTime() - demographicDob.getTime()) / 1000 / 60 / 60 / 24);
                        let tempAgeDays = ageDays;
                        let months = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
                        let currentMonth = 0;
                        let ageMonths = 0;
                        while (tempAgeDays > 0) {
                            tempAgeDays -= months[currentMonth];

                            if (ageDays > 0) {
                                ageMonths++;
                            }

                            if (currentMonth === 11) {
                                currentMonth = 0;
                            } else {
                                currentMonth++;
                            }
                        }
                        let ageWeeks = Math.floor((dateObserved.getTime() - demographicDob.getTime()) / 1000 / 60 / 60 / 24 / 7);
                        let ageYears = dateObserved.getFullYear() - demographicDob.getFullYear();

                        // Deciding which measurement of time to display based on the patients age at the time
                        if (ageDays <= 7) {
                            ageDisplay += ageDays + ' <fmt:message key="form.measurement.daysOld"/>';
                        } else if (ageWeeks <= 4) {
                            ageDisplay += ageWeeks + ' <fmt:message key="form.measurement.weeksOld"/>';
                        } else if (ageMonths <= 12) {
                            ageDisplay += ageMonths + ' <fmt:message key="form.measurement.monthsOld"/>';
                        } else {
                            ageDisplay += ageYears + ' <fmt:message key="form.measurement.yearsOld"/>';
                        }

                        // Prefer the server-formatted calendar day: dates are stored as midnight in the server's
                        // zone, so re-deriving the day from the epoch in the browser's zone can show the previous day.
                        let obsDate = this.dateObservedLocal || (hasObservationDate ? formatLocalIsoDate(dateObserved) : '');

                        // Server-sourced values are rendered via textContent and value (XSS-safe DOM APIs).
                        // Do NOT use innerHTML with these values — stored XSS is possible via clinical data.
                        let dataField = this.dataField;
                        let measuringInstruction = this.measuringInstruction;

                        let anchor = document.createElement('a');
                        anchor.href = '#';
                        anchor.addEventListener('click', function (e) {
                            e.preventDefault();
                            setDemographicMeasurementModalValues(dataField, measuringInstruction, obsDate);
                        });

                        let para = document.createElement('p');
                        para.textContent = dataField + ' ' + measuringInstruction
                            + (hasObservationDate ? ' (' + obsDate + ' - ' + ageDisplay + ')' : '');
                        anchor.appendChild(para);
                        bodyContent.appendChild(anchor);
                    });
                }

                showMeasurementDialog(bodyContent, function (save) {
                    if (save === null) return; // Escape and overlay dismissal leave the form unchanged.
                    let refusals = [];
                    // A picked measurement is already in the chart, unless its value or its date was changed since.
                    let alreadyStored = pickedMeasurement !== null
                        && currentValueInput.value === pickedMeasurement.value
                        && obsDateInput.value === pickedMeasurement.dateObserved;
                    let accepted = !save || alreadyStored;
                    if (save && !alreadyStored) {
                        // If the user clicks save, complete an ajax call that will save a new measurement record to the database
                        local_jQuery.ajax({
                            type: 'POST',
                            url: '<%=request.getContextPath()%>/encounter/MeasurementData?action=saveMeasurement&demographicNo=' + demographicNo + '&appointmentNo=' + appointmentNo + '&type=' + measurementType,
                            data: {
                                value: currentValueInput.value,
                                instruction: instructionSpan.textContent,
                                dateObserved: obsDateInput.value
                            },
                            dataType: 'json',
                            async: false,
                            success: function (data) {
                                // If the JSON data returned states success = true, display success message, else display failed
                                if (data && data.success) {
                                    accepted = true;
                                    showMeasurementToast("<fmt:message key='form.measurement.savedSuccessfully'/>", "success");
                                } else if (data && data.errors && data.errors.length) {
                                    refusals = data.errors;
                                } else {
                                    showMeasurementToast("<fmt:message key='form.measurement.saveFailed'/>", "error");
                                }
                            },
                            error: function () {
                                showMeasurementToast("<fmt:message key='form.measurement.saveFailed'/>", "error");
                            }
                        });
                    }
                    // After the desired measurement is selected and inserted into the input at the top, clicking OK or Save will close the modal and insert the value into the form field
                    if (accepted) {
                        const target = document.getElementById(elementId);
                        if (target.value !== currentValueInput.value) {
                            target.value = currentValueInput.value;
                            // The dialog lives outside the form; notify its autosave and unsaved-change handlers.
                            target.dispatchEvent(new Event('change', { bubbles: true }));
                        }
                    }
                    while (refusalDiv.firstChild) refusalDiv.removeChild(refusalDiv.firstChild);
                    refusals.forEach(function (reason) {
                        let line = document.createElement('div');
                        line.textContent = reason;
                        refusalDiv.appendChild(line);
                    });
                    return refusals.length === 0;
                });
            }
        });
    }

    function setDemographicMeasurementModalValues(currentMeasurementValue, measurementInstruction, currentMeasurementObservationDate) {
        let currentMeasurementValueElement = document.getElementById('currentMeasurementValue');
        let measurementInstructionElement = document.getElementById('measurementInstruction');
        let currentMeasurementObservationDateElement = document.getElementById('currentMeasurementObservationDate');
        currentMeasurementValueElement.value = currentMeasurementValue;
        measurementInstructionElement.textContent = measurementInstruction;
        currentMeasurementObservationDateElement.value = currentMeasurementObservationDate;
        // Read back: a box may show less than it was given, a missing date for example.
        pickedMeasurement = {
            value: currentMeasurementValueElement.value,
            dateObserved: currentMeasurementObservationDateElement.value
        };
    }

    function resetInstructions(measurementType) {
        let measurementInstructionElement = document.getElementById('measurementInstruction');
        measurementInstructionElement.textContent = measurementTypeMap[measurementType].instructions;
    }

    /**
     * Shows a confirm-style dialog with Save and Okay buttons.
     * Calls callback(true) on Save, callback(false) on Okay, callback(null) on dismissal.
     * Supports keyboard dismissal (ESC cancels) and overlay-click to cancel.
     * The dialog closes unless the callback returns false.
     *
     * @param bodyNode - A DOM node to append as the dialog body content
     * @param callback - Called with true on Save, false on Okay, null on Cancel
     */
    function showMeasurementDialog(bodyNode, callback) {
        var overlay = document.createElement('div');
        overlay.className = 'meas-dialog-overlay';

        var dialog = document.createElement('div');
        dialog.className = 'meas-dialog';

        var bodyDiv = document.createElement('div');
        bodyDiv.className = 'meas-dialog-body';
        bodyDiv.appendChild(bodyNode);

        var footer = document.createElement('div');
        footer.className = 'meas-dialog-footer';

        var cancelBtn = document.createElement('button');
        cancelBtn.type = 'button';
        cancelBtn.className = 'meas-btn-cancel';
        cancelBtn.textContent = '<fmt:message key="form.measurement.okay"/>';

        var saveBtn = document.createElement('button');
        saveBtn.type = 'button';
        saveBtn.className = 'meas-btn-save';
        saveBtn.textContent = '<fmt:message key="form.measurement.save"/>';

        footer.appendChild(cancelBtn);
        footer.appendChild(saveBtn);
        dialog.appendChild(bodyDiv);
        dialog.appendChild(footer);
        overlay.appendChild(dialog);
        document.body.appendChild(overlay);

        // Move focus into the dialog so keyboard events are scoped correctly
        dialog.setAttribute('tabindex', '-1');
        dialog.focus();

        function close(result) {
            if (callback && callback(result) === false) return;
            document.removeEventListener('keydown', keyHandler);
            document.body.removeChild(overlay);
        }

        // ESC key cancels the dialog
        function keyHandler(e) {
            if (e.key === 'Escape' || e.keyCode === 27) {
                close(null);
            }
        }
        document.addEventListener('keydown', keyHandler);

        // Click on the overlay background (outside the dialog) cancels
        overlay.addEventListener('click', function (e) {
            if (e.target === overlay) {
                close(null);
            }
        });

        saveBtn.addEventListener('click', function () { close(true); });
        cancelBtn.addEventListener('click', function () { close(false); });
    }

    /**
     * Shows a brief toast notification (auto-dismisses after 3 seconds).
     * @param message text to display
     * @param type "success" or "error"
     */
    function showMeasurementToast(message, type) {
        var toast = document.createElement('div');
        toast.className = 'meas-toast meas-toast-' + type;
        toast.textContent = message;
        document.body.appendChild(toast);
        requestAnimationFrame(function () { toast.classList.add('meas-toast-visible'); });
        setTimeout(function () {
            toast.classList.remove('meas-toast-visible');
            setTimeout(function () { document.body.removeChild(toast); }, 300);
        }, 3000);
    }
</script>
