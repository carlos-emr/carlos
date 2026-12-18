// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const recordCalendarData = document.currentScript.dataset;

Calendar.setup({
    inputField: 'paper_chart_archived_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'archive_date_cal',
    singleClick: true,
    step: 1
});

/* -------------------------------------------------------
 * DOB single-input: calendar picker + hidden-field sync
 * The server expects separate year_of_birth / month_of_birth /
 * date_of_birth parameters; we derive them from the one visible
 * yyyy-mm-dd field every time it changes or the calendar selects.
 * ------------------------------------------------------- */
Calendar.setup({
    inputField: 'dob',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'dob_cal',
    singleClick: true,
    step: 1,
    onSelect: function () {
        syncDobParts();
    }
});

function syncDobParts() {
    var dobEl = document.getElementById('dob');
    var yearEl = document.getElementById('year_of_birth');
    var monthEl = document.getElementById('month_of_birth');
    var dayEl = document.getElementById('date_of_birth');
    var val = dobEl ? dobEl.value.trim() : '';

    if (!yearEl || !monthEl || !dayEl) {
        return;
    }

    yearEl.value = '';
    monthEl.value = '';
    dayEl.value = '';

    var parts = val.match(/^(\d{4})-(\d{2})-(\d{2})$/);
    if (parts) {
        yearEl.value = parts[1];
        monthEl.value = parts[2];
        dayEl.value = parts[3];
    }
}

var dobEl = document.getElementById('dob');
if (dobEl) {
    dobEl.addEventListener('change', syncDobParts);
    dobEl.addEventListener('blur', syncDobParts);
}

if (recordCalendarData.privateConsent === 'true') {
    jQuery(document).ready(function () {
        var countryOfOrigin = jQuery('#countryOfOrigin').val();
        if ('US' != countryOfOrigin) {
            jQuery('#usSigned').hide();
        } else {
            jQuery('#usSigned').show();
        }

        jQuery('#countryOfOrigin').change(function () {
            var countryOfOrigin = jQuery('#countryOfOrigin').val();
            if ('US' == countryOfOrigin) {
                jQuery('#usSigned').show();
            } else {
                jQuery('#usSigned').hide();
            }
        });
    });
}
