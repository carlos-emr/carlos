// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const registrationCalendarData = document.currentScript.dataset;

document.addEventListener('DOMContentLoaded', () => {
    'use strict';
    // Fetch all the forms we want to apply custom Bootstrap validation styles to
    const forms = document.querySelectorAll('.needs-validation');
    // Loop over them and prevent submission
    Array.from(forms).forEach((form) => {
        form.addEventListener(
            'submit',
            (event) => {
                syncInputDobParts();
                if (!form.checkValidity()) {
                    event.preventDefault();
                    event.stopPropagation();
                }
                form.classList.add('was-validated');
            },
            false
        );
    });
});

/* -------------------------------------------------------
 * DOB single-input: calendar picker + hidden-field sync
 * The server expects separate year_of_birth / month_of_birth /
 * date_of_birth parameters; we derive them from the one visible
 * yyyy-mm-dd field every time it changes or the calendar selects.
 * ------------------------------------------------------- */
Calendar.setup({
    inputField: 'inputDOB',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'inputDOB_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        syncInputDobParts();
    }
});
function syncInputDobParts() {
    var dobEl = document.getElementById('inputDOB');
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
Calendar.setup({
    inputField: 'waiting_list_referral_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'referral_date_cal',
    singleClick: true,
    step: 1
});
Calendar.setup({
    inputField: 'patient_status_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'patient_status_date_cal',
    singleClick: true,
    step: 1
});
Calendar.setup({
    inputField: 'roster_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'roster_date_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        parseDateField('roster_date');
    }
});
Calendar.setup({
    inputField: 'end_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'end_date_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        parseDateField('end_date');
    }
});
Calendar.setup({
    inputField: 'date_joined',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'date_joined_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        parseDateField('date_joined');
    }
});
Calendar.setup({
    inputField: 'hc_renew_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'hc_renew_date_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        parseDateField('hc_renew_date');
    }
});
Calendar.setup({
    inputField: 'eff_date',
    ifFormat: '%Y-%m-%d',
    showsTime: false,
    button: 'eff_date_cal',
    singleClick: true,
    step: 1,
    onUpdate: function () {
        parseDateField('eff_date');
    }
});
if (registrationCalendarData.privateConsent === 'true') {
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
