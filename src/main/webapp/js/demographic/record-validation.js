// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const recordValidationData = document.currentScript.dataset;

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
            //alert(dob.value.length);
            typeInOK = true;
        }
        if (dob.value.length != 10) {
            showAlert(i18n.msgWrongDOB);
            typeInOK = false;
        }

        return typeInOK;
    } else {
        return true;
    }
}

function checkName() {
    var typeInOK = false;
    if (
        document.updatedelete.last_name.value != '' &&
        document.updatedelete.first_name.value != '' &&
        document.updatedelete.last_name.value != ' ' &&
        document.updatedelete.first_name.value != ' '
    ) {
        typeInOK = true;
    } else {
        showAlert(i18n.msgNameRequired);
    }
    return typeInOK;
}

function checkDate(yyyy, mm, dd, err_msg) {
    var typeInOK = false;

    if (checkTypeNum(yyyy) && checkTypeNum(mm) && checkTypeNum(dd)) {
        var check_date = new Date(yyyy, mm - 1, dd);
        var now = new Date();
        var year = now.getFullYear();
        var month = now.getMonth() + 1;
        var date = now.getDate();
        //alert(yyyy + " | " + mm + " | " + dd + " " + year + " " + month + " " +date);

        var young = new Date(year, month, date);
        var old = new Date(1800, 1, 1);
        //alert(check_date.getTime() + " | " + young.getTime() + " | " + old.getTime());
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

function checkDob() {
    syncDobParts(); // ensure hidden part-fields reflect current visible input
    var yyyy = document.updatedelete.year_of_birth.value;
    var mm = document.updatedelete.month_of_birth.value;
    var dd = document.updatedelete.date_of_birth.value;

    return checkDate(yyyy, mm, dd, i18n.msgWrongDOB);
}

function isValidDate(day, month, year) {
    month = month - 1;
    dteDate = new Date(year, month, day);
    //alert(dteDate);
    return day == dteDate.getDate() && month == dteDate.getMonth() && year == dteDate.getFullYear();
}

function checkHin() {
    var hin = document.updatedelete.hin.value;
    var province = document.updatedelete.hc_type.value;

    if (!isValidHin(hin, province)) {
        showAlert(i18n.msgWrongHIN);
        return false;
    }

    return true;
}

function rosterStatusChangedNotBlank() {
    if (rosterStatusChanged()) {
        if (document.updatedelete.roster_status.value == '') {
            showAlert(i18n.msgBlankRoster);
            document.updatedelete.roster_status.focus();
            return false;
        }

        return true;
    }
    return false;
}

function rosterStatusDateAllowed() {
    if (document.updatedelete.roster_status.value == '') {
        yyyy = document.updatedelete.roster_date_year.value.trim();
        mm = document.updatedelete.roster_date_month.value.trim();
        dd = document.updatedelete.roster_date_day.value.trim();

        if (yyyy != '' || mm != '' || dd != '') {
            showAlert(i18n.msgForbiddenRosterDate);
            return false;
        }
        return true;
    }
    return true;
}

function rosterStatusDateValid(trueIfBlank) {
    yyyy = document.updatedelete.roster_date_year.value.trim();
    mm = document.updatedelete.roster_date_month.value.trim();
    dd = document.updatedelete.roster_date_day.value.trim();
    var errMsg = i18n.msgWrongRosterDate;

    if (trueIfBlank) {
        errMsg += '<br>' + i18n.msgLeaveBlank;
        if (yyyy == '' && mm == '' && dd == '') return true;
    }
    return checkDate(yyyy, mm, dd, errMsg);
}

function rosterEnrolledToValid(trueIfBlank) {
    var val = document.updatedelete.roster_enrolled_to.value.trim();

    if (trueIfBlank) {
        // blank or non-blank is acceptable when trueIfBlank=true
        return true;
    }

    if (val === '') {
        showAlert(i18n.msgWrongRosterEnrolledTo);
        return false;
    }
    return true;
}

function rosterStatusTerminationDateFilled() {
    yyyy = document.updatedelete.roster_termination_date_year.value.trim();
    mm = document.updatedelete.roster_termination_date_month.value.trim();
    dd = document.updatedelete.roster_termination_date_day.value.trim();

    if (yyyy != '' || mm != '' || dd != '') {
        return true;
    }
    return false;
}

function rosterStatusTerminationReasonFilled() {
    reason = document.updatedelete.roster_termination_reason.value;

    if (reason != '') {
        return true;
    }
    return false;
}

function rosterStatusTerminationDateValid(trueIfBlank) {
    yyyy = document.updatedelete.roster_termination_date_year.value.trim();
    mm = document.updatedelete.roster_termination_date_month.value.trim();
    dd = document.updatedelete.roster_termination_date_day.value.trim();
    var errMsg = i18n.msgWrongRosterTerminationDate;

    if (trueIfBlank) {
        errMsg += '<br>' + i18n.msgLeaveBlank;
        if (yyyy == '' && mm == '' && dd == '') return true;
    }
    return checkDate(yyyy, mm, dd, errMsg);
}

function rosterStatusTerminationReasonNotBlank() {
    if (document.updatedelete.roster_termination_reason.value == '') {
        showAlert(i18n.msgNoTerminationReason);
        return false;
    }
    return true;
}

function patientStatusDateValid(trueIfBlank) {
    var yyyy = document.updatedelete.patientstatus_date_year.value.trim();
    var mm = document.updatedelete.patientstatus_date_month.value.trim();
    var dd = document.updatedelete.patientstatus_date_day.value.trim();

    if (trueIfBlank) {
        if (yyyy == '' && mm == '' && dd == '') return true;
    }
    return checkDate(yyyy, mm, dd, i18n.msgWrongPatientStatusDate);
}

function checkONReferralNo() {
    if (recordValidationData.checkReferral === 'true') {
        // The clinic status module owns the referral field and can be disabled.
        const referralNo = document.updatedelete.r_doctor_ohip?.value;
        if (!referralNo) return;
        if (document.updatedelete.hc_type?.value === 'ON' && referralNo.length !== 6) {
            showAlert(i18n.msgWrongReferral);
        }
    }
}

function newStatus() {
    newOpt = prompt(i18n.msgPromptStatus + ':', '');
    if (newOpt == null) {
        return;
    } else if (newOpt != '') {
        document.updatedelete.patient_status.options[document.updatedelete.patient_status.length] = new Option(
            newOpt,
            newOpt
        );
        document.updatedelete.patient_status.options[document.updatedelete.patient_status.length - 1].selected = true;
    } else {
        showAlert(i18n.msgInvalidEntry);
    }
}

function newStatus1() {
    newOpt = prompt(i18n.msgPromptStatus + ':', '');
    if (newOpt == null) {
        return;
    } else if (newOpt != '') {
        document.updatedelete.roster_status.options[document.updatedelete.roster_status.length] = new Option(
            newOpt,
            newOpt
        );
        document.updatedelete.roster_status.options[document.updatedelete.roster_status.length - 1].selected = true;
    } else {
        showAlert(i18n.msgInvalidEntry);
    }
}
