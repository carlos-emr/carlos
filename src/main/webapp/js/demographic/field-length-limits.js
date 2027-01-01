// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const fieldLengthLimitsData = document.currentScript.dataset;

function applyDemographicFieldLengthLimits() {
    var fieldLengthLimits = {
        last_name: Number(fieldLengthLimitsData.lastName || fieldLengthLimitsData.last_name),
        first_name: Number(fieldLengthLimitsData.firstName || fieldLengthLimitsData.first_name),
        middleNames: Number(fieldLengthLimitsData.middleNames),
        nameUsed: Number(fieldLengthLimitsData.nameUsed),
        pronouns: Number(fieldLengthLimitsData.pronouns),
        gender: Number(fieldLengthLimitsData.gender),
        address: Number(fieldLengthLimitsData.address),
        city: Number(fieldLengthLimitsData.city),
        year_of_birth: Number(fieldLengthLimitsData.yearOfBirth || fieldLengthLimitsData.year_of_birth),
        residentialAddress: Number(fieldLengthLimitsData.residentialAddress),
        residentialCity: Number(fieldLengthLimitsData.residentialCity),
        postal: Number(fieldLengthLimitsData.postal),
        residentialPostal: Number(fieldLengthLimitsData.residentialPostal),
        phone: 40,
        phone2: 40,
        email: Number(fieldLengthLimitsData.email),
        hin: Number(fieldLengthLimitsData.hin),
        ver: Number(fieldLengthLimitsData.ver),
        sin: Number(fieldLengthLimitsData.sin),
        chart_no: Number(fieldLengthLimitsData.chartNo || fieldLengthLimitsData.chart_no),
        r_doctor: Number(fieldLengthLimitsData.rDoctor || fieldLengthLimitsData.r_doctor),
        r_doctor_ohip: Number(fieldLengthLimitsData.rDoctorOhip || fieldLengthLimitsData.r_doctor_ohip),
        // Full class names: add-form-clinical.jsp imports a different WaitingList class.
        alert: Number(fieldLengthLimitsData.alert),
        cust3: Number(fieldLengthLimitsData.cust3),
        waiting_list_note: Number(fieldLengthLimitsData.waitingListNote || fieldLengthLimitsData.waiting_list_note)
    };
    // Fields checked in Unicode code points, as the server counts them, not in UTF-16 units.
    var codePointFields = {
        first_name: true, last_name: true, pronouns: true, gender: true,
        alert: true, cust3: true, waiting_list_note: true
    };

    for (var fieldName in fieldLengthLimits) {
        if (!Object.prototype.hasOwnProperty.call(fieldLengthLimits, fieldName)) {
            continue;
        }

        var fields = document.querySelectorAll('input[name="' + fieldName + '"], textarea[name="' + fieldName + '"]');
        for (var i = 0; i < fields.length; i++) {
            var maximum = fieldLengthLimits[fieldName];
            if (codePointFields[fieldName] === true) {
                // HTML counts UTF-16 units; native VARCHAR/XSD values count Unicode code points.
                fields[i].setAttribute('maxlength', maximum * 2);
                fields[i].setAttribute('data-max-codepoints', maximum);
                (function (field, limit) {
                    function validateFieldLength() {
                        // A textarea line break reads as LF here but is submitted, and stored, as CR LF.
                        var submitted = (field.value || '').replace(/\r?\n/g, '\r\n');
                        var valid = Array.from(submitted).length <= limit;
                        field.setCustomValidity(valid ? '' : fieldLengthLimitsData.demographicCodePointLimitMessage.replace('{0}', limit));
                        return valid;
                    }
                    field.addEventListener('input', validateFieldLength);
                    if (field.form) field.form.addEventListener('submit', function (event) {
                        if (!validateFieldLength()) { event.preventDefault(); field.reportValidity(); }
                    });
                    validateFieldLength();
                })(fields[i], maximum);
            } else {
                fields[i].setAttribute('maxlength', maximum);
            }
        }
    }
}

document.addEventListener('DOMContentLoaded', applyDemographicFieldLengthLimits);
