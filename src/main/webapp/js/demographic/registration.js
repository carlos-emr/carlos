// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const registrationData = document.currentScript.dataset;

// Pre-computed i18n strings, safely encoded for JavaScript
var i18n = {
    msgEnrolledToRequired: registrationData.msgEnrolledToRequired,
    msgRosterDateRequired: registrationData.msgRosterDateRequired,
    promptNewStatus: registrationData.promptNewStatus,
    msgInvalidEntry: registrationData.msgInvalidEntry,
    msgInvalidDOB: registrationData.msgInvalidDOB,
    msgInvalidDOBDate: registrationData.msgInvalidDOBDate,
    msgInvalidHIN: registrationData.msgInvalidHIN,
    msgWrongDate: registrationData.msgWrongDate,
    msgSexRequired: registrationData.msgSexRequired,
    msgInvalidPostalCode: registrationData.msgInvalidPostalCode,
    confirmDuplicatePatient: registrationData.confirmDuplicatePatient,
    confirmClearConsent: registrationData.confirmClearConsent
};

function showAlert(message) {
    alert(String(message).replace(/<br\s*\/?>/gi, '\n'));
}

function aSubmit() {
    parseHINforVC();
    syncInputDobParts();
    syncDateFields();

    if (!checkFormTypeIn()) {
        return false;
    }

    if (registrationData.validatePostal === 'true') {
        if (!isPostalCode()) {
            return false;
        }
    }

    var rosterStatus = document.adddemographic.roster_status ? document.adddemographic.roster_status.value : '';
    if (rosterStatus == 'RO') {
        var rosterEnrolledTo = document.adddemographic.roster_enrolled_to
            ? document.adddemographic.roster_enrolled_to.value
            : '';
        var rosterDateYear = document.adddemographic.roster_date_year
            ? document.adddemographic.roster_date_year.value
            : '';
        var rosterDateMonth = document.adddemographic.roster_date_month
            ? document.adddemographic.roster_date_month.value
            : '';
        var rosterDateDate = document.adddemographic.roster_date_date
            ? document.adddemographic.roster_date_date.value
            : '';

        if (rosterEnrolledTo == '') {
            alert(i18n.msgEnrolledToRequired);
            return false;
        }

        if (rosterDateYear == '' || rosterDateMonth == '' || rosterDateDate == '') {
            alert(i18n.msgRosterDateRequired);
            return false;
        }
    }
    // The optional intake is a separate write. Never send it while validating, or on cancellation.
    if (!document.adddemographic.reportValidity() || !ignoreDuplicates()) return false;
    const intake = document.getElementById('eform_iframe');
    if (intake) intake.contentWindow.document.forms[0]?.submit();

    if (window.opener && !window.opener.closed) {
        window.opener.location.reload(true); // update the search now that it has a new demo that you might want to access
    }
    return true;
}

function upCaseCtrl(ctrl) {
    ctrl.value = ctrl.value.toUpperCase();
}

function checkTypeIn() {
    var dob = document.titlesearch.keyword;
    typeInOK = false;

    if (dob.value.indexOf('%b610054') == 0 && dob.value.length > 18) {
        document.titlesearch.keyword.value = dob.value.substring(8, 18);
        document.titlesearch.search_mode[4].checked = true;
    }

    if (document.titlesearch.search_mode[2].checked) {
        if (dob.value.length == 8) {
            dob.value = dob.value.substring(0, 4) + '-' + dob.value.substring(4, 6) + '-' + dob.value.substring(6, 8);
            typeInOK = true;
        }
        if (dob.value.length != 10) {
            alert(registrationData.msgWrongDOB);
            typeInOK = false;
        }
        return typeInOK;
    } else {
        return true;
    }
}

function checkTypeInAdd() {
    var typeInOK = false;
    if (
        document.adddemographic.last_name.value != '' &&
        document.adddemographic.first_name.value != '' &&
        document.adddemographic.sex.value != ''
    ) {
        if (
            checkTypeNum(document.adddemographic.year_of_birth.value) &&
            checkTypeNum(document.adddemographic.month_of_birth.value) &&
            checkTypeNum(document.adddemographic.date_of_birth.value)
        ) {
            typeInOK = true;
        }
    }
    if (!typeInOK) alert(registrationData.msgMissingFields);
    return typeInOK;
}

function newStatus() {
    let newOpt = prompt(i18n.promptNewStatus, '');
    if (newOpt !== null && newOpt.trim() !== '') {
        document.adddemographic.patient_status.options[document.adddemographic.patient_status.length] = new Option(
            newOpt,
            newOpt
        );
        document.adddemographic.patient_status.options[document.adddemographic.patient_status.length - 1].selected =
            true;
    } else {
        alert(i18n.msgInvalidEntry);
    }
}

function newStatus1() {
    let newOpt = prompt(i18n.promptNewStatus, '');
    if (newOpt !== null && newOpt.trim() !== '') {
        document.adddemographic.roster_status.options[document.adddemographic.roster_status.length] = new Option(
            newOpt,
            newOpt
        );
        document.adddemographic.roster_status.options[document.adddemographic.roster_status.length - 1].selected = true;
    } else {
        alert(i18n.msgInvalidEntry);
    }
}

function checkHINforVC(hin) {
    // Check total length is exactly 12
    // First 10 characters must be digits
    // Last 2 characters must be letters
    return /^\d{10}[A-Za-z]{2}$/.test(hin);
}

function parseHINforVC() {
    if (!document.adddemographic || !document.adddemographic.hin) return;
    const hin = document.adddemographic.hin.value;
    if (checkHINforVC(hin)) {
        const firstTen = hin.substring(0, 10);
        const lastTwo = hin.substring(10);
        document.adddemographic.hin.value = firstTen;
        if (document.adddemographic.ver) {
            document.adddemographic.ver.value = lastTwo;
        }
    }
}

function rs(n, u, w, h, x) {
    args = 'width=' + w + ',height=' + h + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
    remote = window.open(u, n, args);
}

function referralScriptAttach2(elementName, name2) {
    var d = elementName;
    t0 = escape("document.forms[1].elements[\'" + d + "\'].value");
    t1 = escape("document.forms[1].elements[\'" + name2 + "\'].value");
    rs(
        'att',
        registrationData.contextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&param2=' + t1,
        600,
        600,
        1
    );
}

function checkName() {
    return recordInputs.checkNames(document.adddemographic, showAlert, registrationData.msgNameRequired);
}

function checkDob() {
    syncInputDobParts();
    const form = document.adddemographic;
    return checkDate(form.year_of_birth.value, form.month_of_birth.value, form.date_of_birth.value, i18n.msgInvalidDOB);
}

function checkDate(yyyy, mm, dd, err_msg) {
    if (recordInputs.birthDateAllowed(yyyy, mm, dd, 1900)) return true;
    showAlert(err_msg + '<br>' + i18n.msgWrongDate);
    document.adddemographic.inputDOB.focus();
    return false;
}

function isValidDate(day, month, year) {
    month = month - 1;
    dteDate = new Date(year, month, day);
    return day == dteDate.getDate() && month == dteDate.getMonth() && year == dteDate.getFullYear();
}

function checkHin() {
    var hin = document.adddemographic.hin.value;
    var province = document.adddemographic.hc_type.value;

    if (!isValidHin(hin, province)) {
        alert(i18n.msgInvalidHIN);
        return false;
    }

    return true;
}

function checkSex() {
    var sex = document.adddemographic.sex.value;

    if (sex.length == 0) {
        //alert(i18n.msgSexRequired);  //handelled by Boostrap validation
        return false;
    }

    return true;
}

function checkResidentStatus() {
    var rsid = document.adddemographic.rsid;
    if (!rsid) {
        return true;
    }

    var oscarOption = document.querySelector('#rsid option[value="10034"]');
    if (oscarOption && rsid.value == '') {
        rsid.value = '10034';
    }
    return true;
}

function checkAllDate() {
    var typeInOK = false;
    function formValue(name) {
        var field = document.adddemographic[name];
        return field ? field.value : '';
    }

    typeInOK = checkDateYMD(
        formValue('date_joined_year'),
        formValue('date_joined_month'),
        formValue('date_joined_date'),
        'Date Joined'
    );
    if (!typeInOK) {
        return false;
    }

    typeInOK = checkDateYMD(
        formValue('end_date_year'),
        formValue('end_date_month'),
        formValue('end_date_date'),
        'End Date'
    );
    if (!typeInOK) {
        return false;
    }

    typeInOK = checkDateYMD(
        formValue('hc_renew_date_year'),
        formValue('hc_renew_date_month'),
        formValue('hc_renew_date_date'),
        'PCN Date'
    );
    if (!typeInOK) {
        return false;
    }

    typeInOK = checkDateYMD(
        formValue('eff_date_year'),
        formValue('eff_date_month'),
        formValue('eff_date_date'),
        'EFF Date'
    );
    if (!typeInOK) {
        return false;
    }

    return typeInOK;
}

function checkDateYMD(yy, mm, dd, fieldName) {
    var typeInOK = false;
    if (yy.length == 0 && mm.length == 0 && dd.length == 0) {
        typeInOK = true;
    } else if (checkTypeNum(yy) && checkTypeNum(mm) && checkTypeNum(dd)) {
        if (checkDateYear(yy) && checkDateMonth(mm) && checkDateDate(dd) && isValidDate(dd, mm, yy)) {
            typeInOK = true;
        }
    }
    if (!typeInOK) {
        alert("You must type in the right '" + fieldName + "'.");
        return false;
    }
    return typeInOK;
}

function checkDateYear(y) {
    if (y > 1900 && y < 2045) return true;
    return false;
}

function checkDateMonth(y) {
    if (y >= 1 && y <= 12) return true;
    return false;
}

function checkDateDate(y) {
    if (y >= 1 && y <= 31) return true;
    return false;
}

function checkFormTypeIn() {
    if (!checkName()) return false;
    if (!checkDob()) return false;
    if (!checkHin()) return false;
    if (!checkSex()) return false;
    if (!checkResidentStatus()) return false;
    if (!checkAllDate()) return false;
    return true;
}

function checkTitleSex(ttl) {
    // reserved for future use
}

function removeAccents(s) {
    return recordInputs.foldName(s);
}

function autoFillHin() {
    var hcType = document.getElementById('hc_type').value;
    var hinField = document.getElementById('hin');
    var hin = hinField ? hinField.value : '';
    if (hcType == 'QC' && hin == '') {
        var last = document.getElementById('last_name').value;
        var first = document.getElementById('first_name').value;
        var yob = document.getElementById('year_of_birth').value;
        var mob = document.getElementById('month_of_birth').value;
        var dob = document.getElementById('date_of_birth').value;

        last = removeAccents(last.substring(0, 3)).toUpperCase();
        first = removeAccents(first.substring(0, 1)).toUpperCase();
        yob = yob.substring(2, 4);

        var sex = document.getElementById('sex').value;
        if (sex == 'F') {
            mob = Number.parseInt(mob, 10) + 50;
        }

        if (hinField) {
            hinField.value = last + first + yob + mob + dob;
            hinField.focus();
        }
    }
}

function ignoreDuplicates() {
    const form = document.adddemographic;
    // Keep this legacy submit callback synchronous. Never change the AJAX defaults for other widgets.
    const result = jQuery.ajax({
        url: registrationData.contextPath + '/demographicSupport',
        type: 'POST',
        async: false,
        dataType: 'json',
        data: {
            method: 'checkForDuplicates',
            lastName: form.last_name.value.trim(),
            firstName: form.first_name.value.trim()
        }
    });
    if (result.status !== 200 || typeof result.responseJSON?.hasDuplicates !== 'boolean') {
        showAlert(registrationData.msgDuplicateUnavailable);
        return false;
    }
    return !result.responseJSON.hasDuplicates || confirm(i18n.confirmDuplicatePatient);
}

function isPostalCode() {
    return !isCanadian() || recordInputs.checkPostal(document.adddemographic.postal, i18n.msgInvalidPostalCode);
}

function isCanadian() {
    const province = document.adddemographic.province.value;
    return !province.includes('US') && province !== 'OT';
}

function consentClearBtn(radioBtnName) {
    if (confirm(i18n.confirmClearConsent)) {
        var ele = document.getElementsByName(radioBtnName);
        for (var i = 0; i < ele.length; i++) {
            ele[i].checked = false;
        }

        var consentDate = document.getElementById('consentDate_' + radioBtnName);
        if (consentDate) {
            consentDate.style.display = 'none';
        }
    }
}

function syncDateFields() {
    ['roster_date', 'date_joined', 'end_date', 'hc_renew_date', 'eff_date'].forEach(parseDateField);
}

function parseDateField(fieldId) {
    const field = document.getElementById(fieldId);
    if (!field) return;
    const input = field.value;

    let year = '';
    let month = '';
    let day = '';

    if (input) {
        const [y, m, d] = input.split('-');
        year = y || '';
        month = m || '';
        day = d || '';
    }
    const yearField = document.querySelector('input[name="' + fieldId + '_year"]');
    const monthField = document.querySelector('input[name="' + fieldId + '_month"]');
    const dateField = document.querySelector('input[name="' + fieldId + '_date"]');
    if (yearField) yearField.value = year;
    if (monthField) monthField.value = month;
    if (dateField) dateField.value = day;
}

if (registrationData.isoEnabled === 'true') {
    jQuery(document).ready(function () {
        jQuery('#country').on('change', function () {
            updateProvinces('');
        });

        jQuery('#residentialCountry').on('change', function () {
            updateResidentialProvinces('');
        });

        jQuery.ajax({
            type: 'POST',
            url: registrationData.contextPath + '/demographicSupport',
            data: 'method=getCountryAndProvinceCodes',
            dataType: 'json',
            success: function (data) {
                jQuery('#country').append(jQuery('<option>').text('').attr('value', ''));
                jQuery.each(data, function (i, value) {
                    jQuery('#country').append(jQuery('<option>').text(value.label).attr('value', value.value));
                });

                var start = registrationStart('country', 'province');
                jQuery('#country').val(start.country);
                updateProvinces(start.province);
            }
        });

        jQuery.ajax({
            type: 'POST',
            url: registrationData.contextPath + '/demographicSupport',
            data: 'method=getCountryAndProvinceCodes',
            dataType: 'json',
            success: function (data) {
                jQuery('#residentialCountry').append(jQuery('<option>').text('').attr('value', ''));
                jQuery.each(data, function (i, value) {
                    jQuery('#residentialCountry').append(
                        jQuery('<option>').text(value.label).attr('value', value.value)
                    );
                });

                var start = registrationStart('residentialCountry', 'residentialProvince');
                jQuery('#residentialCountry').val(start.country);
                updateResidentialProvinces(start.province);
            }
        });
    });

    // The Canadian province of the address a laboratory report brought along (QC, CA-QC), as a bare code.
    // Anything else is no province the list surely has, and the clinic's own stands.
    function laboratoryProvince(provinceId) {
        const reported = document.getElementById(provinceId)?.dataset?.labProvince ?? '';
        const code = reported.trim().toUpperCase().replace(/^CA-/, '');
        return CANADIAN_PROVINCE_CODES.includes(code) ? code : undefined;
    }

    // What was posted before a refused phone number, else the laboratory report's province,
    // else the clinic's own. A default that names no country (OT) leaves both lists blank.
    function registrationStart(countryId, provinceId) {
        const posted = document.getElementById(provinceId)?.dataset?.phonePostback;
        const start = provinceListStart(
            posted ?? laboratoryProvince(provinceId) ?? registrationData.defaultProvince, '');
        const country = document.getElementById(countryId)?.dataset?.phonePostback ?? start.country;
        return { country: country, province: country ? start.province : '' };
    }

    function selectRegistrationProvince(selector, province) {
        // ISO divisions have no blank entry. Without one, a clear would omit the field on submit.
        if (province === '') {
            jQuery(selector).append(jQuery('<option>').text('').attr('value', ''));
        }
        if (province != null) {
            jQuery(selector).val(province);
        }
    }

    function updateProvinces(province) {
        var country = jQuery('#country').val();
        jQuery.ajax({
            type: 'POST',
            url: registrationData.contextPath + '/demographicSupport',
            data: 'method=getCountryAndProvinceCodes&country=' + country,
            dataType: 'json',
            success: function (data) {
                jQuery('#province').empty();
                jQuery.each(data, function (i, value) {
                    jQuery('#province').append(jQuery('<option>').text(value.label).attr('value', value.value));
                });

                selectRegistrationProvince('#province', province);
            }
        });
    }

    function updateResidentialProvinces(province) {
        var country = jQuery('#residentialCountry').val();
        jQuery.ajax({
            type: 'POST',
            url: registrationData.contextPath + '/demographicSupport',
            data: 'method=getCountryAndProvinceCodes&country=' + country,
            dataType: 'json',
            success: function (data) {
                jQuery('#residentialProvince').empty();
                jQuery.each(data, function (i, value) {
                    jQuery('#residentialProvince').append(
                        jQuery('<option>').text(value.label).attr('value', value.value)
                    );
                });

                selectRegistrationProvince('#residentialProvince', province);
            }
        });
    }
}
