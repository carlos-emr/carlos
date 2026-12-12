// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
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
    if (document.getElementById('eform_iframe') != null) {
        var eformDocument = document.getElementById('eform_iframe').contentWindow.document;
        if (eformDocument.forms && eformDocument.forms.length > 0) {
            eformDocument.forms[0].submit();
        }
    }

    if (!checkFormTypeIn()) {
        return false;
    }

    if (!ignoreDuplicates()) {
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
    var typeInOK = false;
    if (
        document.adddemographic.last_name.value != '' &&
        document.adddemographic.first_name.value != '' &&
        document.adddemographic.last_name.value != ' ' &&
        document.adddemographic.first_name.value != ' '
    ) {
        typeInOK = true;
    }
    return typeInOK;
}

function checkDob() {
    syncInputDobParts(); // ensure hidden part-fields reflect current visible input
    var typeInOK = false;
    var yyyy = document.adddemographic.year_of_birth.value;
    var mm = document.adddemographic.month_of_birth.value;
    var dd = document.adddemographic.date_of_birth.value;

    return checkDate(yyyy, mm, dd, i18n.msgInvalidDOB);
}

function checkDate(yyyy, mm, dd, err_msg) {
    var typeInOK = false;

    if (checkTypeNum(yyyy) && checkTypeNum(mm) && checkTypeNum(dd)) {
        var check_date = new Date(yyyy, mm - 1, dd);

        var young = new Date();
        young.setDate(young.getDate() + 1); // allow to register newborns born today
        var old = new Date(1900, 0, 1);

        if (check_date.getTime() <= young.getTime() && check_date.getTime() >= old.getTime() && yyyy.length == 4) {
            typeInOK = true;
        }
        if (yyyy == '0000') {
            typeInOK = false;
        }
    }

    if (!isValidDate(dd, mm, yyyy) || !typeInOK) {
        showAlert(err_msg + '<br>' + i18n.msgWrongDate);
        typeInOK = false;
    }

    return typeInOK;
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
        if (checkDateYear(yy) && checkDateMonth(mm) && checkDateDate(dd)) {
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
    if (document.getElementById('eform_iframe') != null) {
        var eformDocument = document.getElementById('eform_iframe').contentWindow.document;
        if (eformDocument.forms && eformDocument.forms.length > 0) {
            eformDocument.forms[0].submit();
        }
    }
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
    var r = s.toLowerCase();
    r = r.replace(new RegExp('\\s', 'g'), '');
    r = r.replace(new RegExp('[àáâãäå]', 'g'), 'a');
    r = r.replace(new RegExp('ç', 'g'), 'c');
    r = r.replace(new RegExp('[èéêë]', 'g'), 'e');
    r = r.replace(new RegExp('[ìíîï]', 'g'), 'i');
    r = r.replace(new RegExp('ñ', 'g'), 'n');
    r = r.replace(new RegExp('[òóôõö]', 'g'), 'o');
    r = r.replace(new RegExp('[ùúûü]', 'g'), 'u');
    r = r.replace(new RegExp('[ýÿ]', 'g'), 'y');
    r = r.replace(new RegExp('\\W', 'g'), '');
    return r;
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
            mob = parseInt(mob) + 50;
        }

        if (hinField) {
            hinField.value = last + first + yob + mob + dob;
            hinField.focus();
        }
    }
}

function ignoreDuplicates() {
    let ignore = true;
    const lastName = jQuery('#last_name').val().trim();
    const firstName = jQuery('#first_name').val().trim();

    if (!lastName || !firstName) {
        return true;
    }
    jQuery.ajaxSetup({ async: false });
    let findDuplicate = jQuery.post(registrationData.contextPath + '/demographicSupport', {
        method: 'checkForDuplicates',
        lastName: lastName,
        firstName: firstName
    });
    findDuplicate.done(function (data) {
        if (data.hasDuplicates) {
            console.log(data);
            ignore = confirm(i18n.confirmDuplicatePatient);
        }
    });
    jQuery.ajaxSetup({ async: true });
    return ignore;
}

function isPostalCode() {
    if (isCanadian()) {
        e = document.adddemographic.postal;
        postalcode = e.value;

        rePC = new RegExp(/(^s*([a-z](\s)?\d(\s)?){3}$)s*/i);

        if (!rePC.test(postalcode)) {
            e.focus();
            alert(i18n.msgInvalidPostalCode);
            return false;
        }
    }

    return true;
}

function isCanadian() {
    e = document.adddemographic.province;
    var province = e.options[e.selectedIndex].value;

    if (province.indexOf('US') > -1 || province == 'OT') {
        return false;
    }
    return true;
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

                var defaultProvince = registrationData.defaultProvince;
                var defaultCountry = '';

                if (defaultProvince == '' && defaultCountry == '') {
                    defaultProvince = 'CA-ON';
                }
                defaultCountry = defaultProvince.substring(0, defaultProvince.indexOf('-'));

                jQuery('#country').val(defaultCountry);
                updateProvinces(defaultProvince);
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

                var defaultProvince = registrationData.defaultProvince;
                var defaultCountry = '';

                if (defaultProvince == '' && defaultCountry == '') {
                    defaultProvince = 'CA-ON';
                }
                defaultCountry = defaultProvince.substring(0, defaultProvince.indexOf('-'));

                jQuery('#residentialCountry').val(defaultCountry);
                updateResidentialProvinces(defaultProvince);
            }
        });
    });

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

                if (province != null) {
                    jQuery('#province').val(province);
                }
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

                if (province != null) {
                    jQuery('#residentialProvince').val(province);
                }
            }
        });
    }
}
