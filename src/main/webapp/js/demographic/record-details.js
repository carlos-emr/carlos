// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const recordDetailsData = document.currentScript.dataset;

function showEdit() {
    if (!document.getElementById('editBtn')) return;
    document.getElementById('editDemographic').style.display = 'table';
    document.getElementById('viewDemographics2').style.display = 'none';
    document.getElementById('updateButton').style.display = 'block';
    document.getElementById('editDemographicWrapper').classList.add('editing');
    var swipeBtn = document.getElementById('swipeButton');
    if (swipeBtn) swipeBtn.style.display = 'none';
    var editBtn = document.getElementById('editBtn');
    if (editBtn) editBtn.style.display = 'none';
    var closeBtn = document.getElementById('closeBtn');
    if (closeBtn) closeBtn.style.display = 'inline';
}

function showHideDetail() {
    if (!document.getElementById('editBtn')) return;
    showHideItem('editDemographic');
    showHideItem('viewDemographics2');
    showHideItem('updateButton');
    if (document.getElementById('swipeButton')) showHideItem('swipeButton');

    showHideBtn('editBtn');
    showHideBtn('closeBtn');
    document
        .getElementById('editDemographicWrapper')
        .classList.toggle('editing', document.getElementById('viewDemographics2').style.display === 'none');
}

// Used to display demographic sections, where sections is an array of id's for
// div elements with class "demographicSection"
function showHideMobileSections(sections) {
    showHideItem('mobileDetailSections');
    for (var i = 0; i < sections.length; i++) {
        showHideItem(sections[i]);
    }
    const cancel = document.getElementById('cancelButton');
    if (!cancel) return;
    if (cancel.dataset.activeSections) {
        cancel.value = cancel.dataset.originalLabel;
        delete cancel.dataset.activeSections;
    } else {
        cancel.dataset.originalLabel = cancel.value;
        cancel.dataset.activeSections = sections.join(',');
        cancel.value = i18n.btnBack;
    }
}

function showHideItem(id) {
    var el = document.getElementById(id);
    if (!el) return;
    if (el.style.display === 'inline' || el.style.display === 'block' || el.style.display === 'table') {
        el.style.display = 'none';
    } else {
        el.style.display = el.tagName === 'TABLE' ? 'table' : 'block';
    }
}

function showHideBtn(id) {
    var el = document.getElementById(id);
    if (!el) return;
    if (el.style.display === 'none') {
        el.style.display = 'inline';
    } else {
        el.style.display = 'none';
    }
}

function showItem(id) {
    document.getElementById(id).style.display = 'inline';
}

function hideItem(id) {
    document.getElementById(id).style.display = 'none';
}

var demographicNo = recordDetailsData.patient;

function checkRosterStatus2() {
    return true;
}

jQuery(document).ready(function ($) {
    jQuery('a.popup').click(function () {
        var $me = jQuery(this);
        var name = $me.attr('title');
        var rel = $me.attr('rel');
        var content = jQuery('#' + rel).html();
        var win = window.open(
            null,
            name,
            'height=250,width=600,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes'
        );
        jQuery(win.document.body).html(content);
        return false;
    });
});

var addressHistory = '';
var homePhoneHistory = '';
var workPhoneHistory = '';
var cellPhoneHistory = '';

// The history values are the patient's own text: the popup shows them as text, not as markup.
function historyText(value) {
    return String(value).replace(/[&<>"']/g, function (c) {
        return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
}

function generateMarkup(addresses, type, header) {
    var markup = '<table border="0" cellpadding="2" cellspacing="2" width="200px">';
    markup += '<tr><th><b>Date Entered</b></th><th><b>' + header + '</b></th></tr>';
    for (var x = 0; x < addresses.length; x++) {
        if (addresses[x].type == type) {
            markup +=
                '<tr><td>' +
                historyText(addresses[x].dateSeen) +
                '</td><td>' +
                historyText(addresses[x].name) +
                '</td></tr>';
        }
    }
    markup += '</table>';
    return markup;
}

function updatePaperArchive(paperArchiveSel) {
    var val = jQuery('#paper_chart_archived').val();
    if (val == '' || val == 'NO') {
        jQuery('#paper_chart_archived_date').val('');
        jQuery('#paper_chart_archived_program').val('');
    }
    if (val == 'YES') {
        jQuery('#paper_chart_archived_program').val(recordDetailsData.currentProgram);
    }
}

function updatePatientStatusDate() {
    var d = new Date();
    document.updatedelete.patientstatus_date_year.value = d.getFullYear();
    var mth = '' + (d.getMonth() + 1);
    if (mth.length == 1) {
        mth = '0' + mth;
    }
    document.updatedelete.patientstatus_date_month.value = mth;
    var day = '' + d.getDate();
    if (day.length == 1) {
        day = '0' + day;
    }
    document.updatedelete.patientstatus_date_day.value = day;
}

jQuery(document).ready(function () {
    var addresses;

    jQuery
        .getJSON(
            recordDetailsData.contextPath + '/demographicSupport',
            {
                method: 'getAddressAndPhoneHistoryAsJson',
                demographicNo: demographicNo
            },
            function (response) {
                if (Array.isArray(response)) {
                    addresses = response;
                } else {
                    var arr = new Array();
                    arr[0] = response;
                    addresses = arr;
                }

                addressHistory = generateMarkup(addresses, 'address', 'Address');
                homePhoneHistory = generateMarkup(addresses, 'phone', 'Phone #');
                workPhoneHistory = generateMarkup(addresses, 'phone2', 'Phone #');
                cellPhoneHistory = generateMarkup(addresses, 'cell', 'Phone #');
                document.dispatchEvent(new CustomEvent('record-history', { detail: addresses }));
            }
        )
        .fail(function () {
            document.dispatchEvent(new CustomEvent('record-history', { detail: null }));
        });
});

function consentClearBtn(radioBtnName) {
    if (confirm(i18n.msgConfirmClearConsent)) {
        //clear out opt-in/opt-out radio buttons
        var ele = document.getElementsByName(radioBtnName);
        var preset = document.getElementById('consentPreset_' + radioBtnName).value;

        for (var i = 0; i < ele.length; i++) {
            ele[i].checked = false;
        }

        //hide consent date field from displaying
        var consentDate = document.getElementById('consentDate_' + radioBtnName);

        if (consentDate) {
            consentDate.style.display = 'none';
        }

        // is the user trying to clear an old consent or are they just curious what the clear button does.
        if (preset === 'true') {
            // set the delete parameter to update the deleted status in the database entry.
            document.getElementById('deleteConsent_' + radioBtnName).value = 1;
        }
    }
}

function updateEnrolledTo() {
    var rosterSelect = document.getElementById('roster_status');
    if (rosterSelect.value == 'RO') {
        var mrp = document.getElementById('mrp');
        var enrolledTo = document.getElementById('enrolledTo');
        // The clinic can switch off the clinic status section, which has the MRP list.
        if (mrp && enrolledTo.value != mrp.value && confirm(i18n.msgConfirmEnrolledToMRP)) {
            // The MRP list can offer a provider this list does not: one who is no longer
            // an active doctor and is listed only because the patient is assigned to them
            // (#7003). A select given a value none of its options has selects nothing, and
            // the save would then clear Enrolled To. Offer that provider here first.
            var chosen = mrp.options[mrp.selectedIndex];
            var offered = false;
            for (var i = 0; i < enrolledTo.options.length; i++) {
                if (enrolledTo.options[i].value == mrp.value) {
                    offered = true;
                }
            }
            if (chosen && !offered) {
                enrolledTo.add(new Option(chosen.text, chosen.value));
            }
            enrolledTo.value = mrp.value;
        }
    } else {
        if (
            document.getElementById('enrolledTo').value != '' &&
            confirm(i18n.msgConfirmClearEnrolledTo.replace('{0}', rosterSelect.value))
        ) {
            document.getElementById('enrolledTo').value = '';
        }
    }
}

function validateHC() {
    const hin = jQuery('#hinBox').val();
    const ver = jQuery('#verBox').val();
    const hcType = jQuery('#hcTypeBox').val();

    jQuery.ajax({
        type: 'POST',
        url: recordDetailsData.contextPath + '/ws/rs/patientDetailStatusService/validateHC',
        data: JSON.stringify({ hin: hin, ver: ver }),
        dataType: 'json',
        contentType: 'application/json',
        success: function (data) {
            showAlert(data.checked === false ? healthCardNotChecked(data) : data.responseDescription);
        },
        error: function (data) {
            showAlert(i18n.msgAjaxError);
        }
    });
}

// The Ministry's service refused the clinic's login or could not be reached: that says nothing about the card.
function healthCardNotChecked(data) {
    const reason = [data.ebsFaultDescription, data.ebsFaultCode && '(' + data.ebsFaultCode + ')'].filter(Boolean).join(' ');
    return i18n.msgHealthCardNotChecked + (reason ? '\n' + i18n.msgHealthCardNotCheckedReason + ' ' + reason : '');
}
