// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const recordLabelsAndAlertsData = document.currentScript.dataset;

var i18n = {
    msgWrongDOB:                  recordLabelsAndAlertsData.msgWrongDOB,
    msgNameRequired:              recordLabelsAndAlertsData.msgNameRequired,
    msgWrongDate:                 recordLabelsAndAlertsData.msgWrongDate,
    msgWrongHIN:                  recordLabelsAndAlertsData.msgWrongHIN,
    msgBlankRoster:               recordLabelsAndAlertsData.msgBlankRoster,
    msgForbiddenRosterDate:       recordLabelsAndAlertsData.msgForbiddenRosterDate,
    msgLeaveBlank:                recordLabelsAndAlertsData.msgLeaveBlank,
    msgWrongRosterDate:           recordLabelsAndAlertsData.msgWrongRosterDate,
    msgWrongRosterEnrolledTo:     recordLabelsAndAlertsData.msgWrongRosterEnrolledTo,
    msgWrongRosterTerminationDate:recordLabelsAndAlertsData.msgWrongRosterTerminationDate,
    msgNoTerminationReason:       recordLabelsAndAlertsData.msgNoTerminationReason,
    msgWrongPatientStatusDate:    recordLabelsAndAlertsData.msgWrongPatientStatusDate,
    msgWrongReferral:             recordLabelsAndAlertsData.msgWrongReferral,
    msgPromptStatus:              recordLabelsAndAlertsData.msgPromptStatus,
    msgInvalidEntry:              recordLabelsAndAlertsData.msgInvalidEntry,
    btnCancel:                    recordLabelsAndAlertsData.btnCancel,
    btnBack:                      recordLabelsAndAlertsData.btnBack,
    msgConfirmClearConsent:       recordLabelsAndAlertsData.msgConfirmClearConsent,
    msgConfirmEnrolledToMRP:      recordLabelsAndAlertsData.msgConfirmEnrolledToMRP,
    msgConfirmClearEnrolledTo:    recordLabelsAndAlertsData.msgConfirmClearEnrolledTo,
    msgAjaxError:                 recordLabelsAndAlertsData.msgAjaxError,
    msgHealthCardNotChecked:      recordLabelsAndAlertsData.msgHealthCardNotChecked,
    msgHealthCardNotCheckedReason:recordLabelsAndAlertsData.msgHealthCardNotCheckedReason
};

function showAlert(message) {
    var container = document.getElementById('carlos-alert-container');
    var alertDiv = document.createElement('div');
    alertDiv.className = 'alert alert-warning alert-dismissible fade show';
    alertDiv.setAttribute('role', 'alert');
    var text = document.createElement('span');
    text.style.whiteSpace = 'pre-line';
    text.textContent = String(message).replace(/<br\s*\/?>/gi, '\n');
    alertDiv.appendChild(text);
    var closeButton = document.createElement('button');
    closeButton.type = 'button';
    closeButton.className = 'btn-close';
    closeButton.setAttribute('data-bs-dismiss', 'alert');
    closeButton.setAttribute('aria-label', 'Close');
    alertDiv.appendChild(closeButton);
    container.appendChild(alertDiv);
}
