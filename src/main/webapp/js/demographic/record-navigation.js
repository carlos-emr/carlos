// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const recordNavigationData = document.currentScript.dataset;

var openEncounterInTab = recordNavigationData.openEncounterInTab === 'true';

function rs(n, u, w, h, x) {
    args = 'width=' + w + ',height=' + h + ',resizable=yes,scrollbars=yes,status=0,top=360,left=30';
    remote = window.open(u, n, args);
    if (remote != null) {
        if (remote.opener == null) remote.opener = self;
    }
    if (x == 1) {
        return remote;
    }
}

var awnd = null;
function ScriptAttach() {
    awnd = rs('swipe', 'zdemographicswipe.htm', 600, 600, 1);
    awnd.focus();
}

function setfocus() {
    this.focus();
    // A user without the right to search patients has no search form on this page.
    if (!document.titlesearch) return;
    document.titlesearch.keyword.focus();
    document.titlesearch.keyword.select();
}
function upCaseCtrl(ctrl) {
    ctrl.value = ctrl.value.toUpperCase();
}
function popupPage(vheight, vwidth, varpage) {
    //open a new popup window
    var page = '' + varpage;
    if (openEncounterInTab) {
        return popupTab(page);
    }
    windowprops =
        'height=' +
        vheight +
        ',width=' +
        vwidth +
        ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20';
    var popup = window.open(page, 'demodetail', windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
        popup.focus();
    }
}

function popupEChart(vheight, vwidth, varpage) {
    //open a new popup window
    var page = '' + varpage;
    if (openEncounterInTab) {
        return popupTab(page);
    }
    windowprops =
        'height=' +
        vheight +
        ',width=' +
        vwidth +
        ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20';
    var popup = window.open(page, 'encounter', windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
        popup.focus();
    }
}
function popupOscarRx(vheight, vwidth, varpage) {
    //open a new popup window
    var page = varpage;
    if (openEncounterInTab) {
        return popupTab(page);
    }
    windowprops =
        'height=' +
        vheight +
        ',width=' +
        vwidth +
        ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
    var popup = window.open(varpage, 'rx', windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
        popup.focus();
    }
}
function popupS(varpage) {
    if (!window.focus) return true;
    var href;
    if (typeof varpage == 'string') href = varpage;
    else href = varpage.href;
    window.open(href, 'fullwin', ',type=fullWindow,fullscreen,scrollbars=yes');
    return false;
}

function checkRosterStatus() {
    // The clinic can switch the rostering section off: nothing to check, and nothing is saved from it.
    if (!document.updatedelete.roster_status) return true;
    if (rosterStatusChangedNotBlank()) {
        if (document.updatedelete.roster_status.value == 'RO') {
            //Patient rostered
            if (!rosterStatusDateValid(false)) return false;
            if (!rosterEnrolledToValid(false)) return false;
            if (rosterStatusTerminationDateFilled() || rosterStatusTerminationReasonFilled()) {
                alert('Please clear the roster termination date and roster termination reason fields');
                return false;
            }
            return true;
        } else if (document.updatedelete.roster_status.value == 'TE') {
            if (!rosterStatusDateValid(false)) return false;
            if (!rosterStatusTerminationDateValid(false)) return false;
            if (!rosterStatusTerminationReasonNotBlank()) return false;
            return true;
        } else {
            return true;
        }
    }

    if (!rosterStatusDateAllowed()) return false;
    // Existing rosters may lack a date or physician. Require both only when editing the enrolment.
    var requireEnrolment = document.updatedelete.roster_status.value === 'RO' && rosterDetailsChanged();
    if (!rosterStatusDateValid(!requireEnrolment)) return false;
    if (requireEnrolment && !rosterEnrolledToValid(false)) return false;
    return rosterStatusTerminationDateValid(true);
}

function rosterDetailsChanged() {
    var form = document.updatedelete;
    var enrolled = form.roster_enrolled_to;
    // With no explicit selection the browser defaults to the first (blank) option.
    var original = Array.from(enrolled.options).find(function (option) {
        return option.defaultSelected;
    });
    return (
        enrolled.value !== (original ? original.value : '') ||
        form.roster_date_year.value !== form.roster_date_year.defaultValue ||
        form.roster_date_month.value !== form.roster_date_month.defaultValue ||
        form.roster_date_day.value !== form.roster_date_day.defaultValue
    );
}

function rosterStatusChanged() {
    return document.updatedelete.initial_rosterstatus.value != document.updatedelete.roster_status.value;
}
function checkPatientStatus() {
    if (patientStatusChanged()) {
        return patientStatusDateValid(false);
    }
    return patientStatusDateValid(true);
}

function patientStatusChanged() {
    return document.updatedelete.initial_patientstatus.value != document.updatedelete.patient_status.value;
}
function checkSex() {
    var sex = document.updatedelete.sex.value;

    if (sex.length == 0) {
        alert('You must select a Gender.');
        return false;
    }

    return true;
}

function checkTypeInEdit() {
    if (!checkName()) return false;
    if (!checkDob()) return false;
    if (!checkHin()) return false;
    if (!checkSex()) return false;
    if (recordNavigationData.validatePostal === 'true') {
        if (!isPostalCode(true)) return false;
    }
    if (!checkRosterStatus()) return false;
    if (!checkPatientStatus()) return false;
    if (!checkEditCalendarDates()) return false;
    return true;
}

function checkEditCalendarDates() {
    var form = document.updatedelete;
    var fields = [
        ['date_joined', 'Date Joined'],
        ['end_date', 'End Date'],
        ['eff_date', 'EFF Date'],
        ['hc_renew_date', 'HC Renew Date'],
    ];
    for (var i = 0; i < fields.length; i++) {
        var prefix = fields[i][0];
        var label = fields[i][1];
        var yEl = form[prefix + '_year'];
        var mEl = form[prefix + '_month'];
        var dEl = form[prefix + '_date'];
        if (!yEl || !mEl || !dEl || yEl.disabled || mEl.disabled || dEl.disabled) {
            continue;
        }
        var yy = yEl.value.trim();
        var mm = mEl.value.trim();
        var dd = dEl.value.trim();
        if (yy === '' && mm === '' && dd === '') {
            continue;
        }
        if (
            !/^\d{4}$/.test(yy) ||
            !/^\d{1,2}$/.test(mm) ||
            !/^\d{1,2}$/.test(dd) ||
            Number(yy) <= 0 ||
            !isValidDate(Number(dd), Number(mm), Number(yy))
        ) {
            var msg = "You must type in the right '" + label + "'.";
            if (typeof showAlert === 'function') {
                showAlert(msg);
            } else {
                alert(msg);
            }
            return false;
        }
    }
    return true;
}

//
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
        recordNavigationData.contextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&param2=' + t1,
        600,
        600,
        1
    );
}
function removeAccents(s) {
    return recordInputs.foldName(s);
}

function isPostalCode(allowUnchanged) {
    if (isCanadian()) {
        const e = document.updatedelete.postal;
        const postalcode = e.value;

        // Existing records may have no postal code or a legacy value. Keep unrelated
        // edits savable; field changes and newly entered values still need validation.
        if (
            allowUnchanged === true &&
            postalcode === e.defaultValue &&
            document.updatedelete.province.value === e.dataset.originalProvince
        )
            return true;

        return recordInputs.checkPostal(e, recordNavigationData.msgInvalidPostalCode);
    }
    return true;
}

function isPostalCode2() {
    const form = document.updatedelete;
    if (!form.residentialPostal.value.trim() || !isCanadian(form.residentialProvince)) return true;
    return recordInputs.checkPostal(form.residentialPostal, recordNavigationData.msgInvalidPostalCode);
}

function isCanadian(field = document.updatedelete.province) {
    const province = field?.value;
    return !!province && !province.includes('US') && province !== 'OT';
}

function updateProvinces(province) {
    updateProvinceOptions('#country', '#province', province);
}

function updateResidentialProvinces(province) {
    updateProvinceOptions('#residentialCountry', '#residentialProvince', province);
}

function updateProvinceOptions(countrySelector, provinceSelector, province) {
    var country = jQuery(countrySelector).val();
    jQuery.ajax({
        type: 'POST',
        url: ctx + '/demographicSupport',
        data: 'method=getCountryAndProvinceCodes&country=' + encodeURIComponent(country || ''),
        dataType: 'json',
        success: function (data) {
            jQuery(provinceSelector).empty();
            jQuery.each(data, function (i, value) {
                jQuery(provinceSelector).append(jQuery('<option>').text(value.label).attr('value', value.value));
            });
            if (province != null) {
                jQuery(provinceSelector).val(province);
            }
        }
    });
}

function setProvince(sdCode) {
    jQuery('#country').on('change', function () {
        updateProvinces('');
    });

    jQuery.ajax({
        type: 'POST',
        url: ctx + '/demographicSupport',
        data: 'method=getCountryAndProvinceCodes',
        dataType: 'json',
        success: function (data) {
            jQuery('#country').append(jQuery('<option>').text('').attr('value', ''));
            jQuery.each(data, function (i, value) {
                jQuery('#country').append(jQuery('<option>').text(value.label).attr('value', value.value));
            });

            if (sdCode.indexOf('-') != -1) {
                jQuery('#country').val(sdCode.split('-')[0]);
            } else {
                // jQuery("#country").val('CA');
            }

            updateProvinces(sdCode);
        }
    });
}

function setResidentialProvince(sdCode) {
    jQuery('#residentialCountry').on('change', function () {
        updateResidentialProvinces('');
    });

    jQuery.ajax({
        type: 'POST',
        url: ctx + '/demographicSupport',
        data: 'method=getCountryAndProvinceCodes',
        dataType: 'json',
        success: function (data) {
            jQuery('#residentialCountry').append(jQuery('<option>').text('').attr('value', ''));
            jQuery.each(data, function (i, value) {
                jQuery('#residentialCountry').append(jQuery('<option>').text(value.label).attr('value', value.value));
            });

            if (sdCode.indexOf('-') != -1) {
                jQuery('#residentialCountry').val(sdCode.split('-')[0]);
            } else {
                // jQuery("#residentialCountry").val('CA');
            }

            updateResidentialProvinces(sdCode);
        }
    });
}
