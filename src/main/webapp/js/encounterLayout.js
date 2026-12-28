/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Extracted from newEncounterLayout.jsp and modified by CARLOS Contributors (2026).
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
// Shared with the classic chart and ChartSpace's notes frame.
var encounter = document.currentScript.dataset;
var chartSpaceNotesOnly = encounter.notesOnly === 'true';
var appointmentNo = Number(encounter.appointment);
var savedNoteId = 0;
var ctx, demographicNo, providerNo;

jQuery(document).ready(function () {
    if (encounter.maximize === 'yes') {
        window.resizeTo(screen.width, screen.height);
    } else if (Number(encounter.width) > 0 && Number(encounter.height) > 0) {
        window.resizeTo(Number(encounter.width), Number(encounter.height));
    }
});


jQuery(document).ready( function () {
    if (encounter.resident !== 'true') return;
    jQuery("input[name='reviewed']").change(function () {

            if (jQuery("input[name='reviewed']:checked").val() == "true") {
                if (jQuery(".supervisor").is(":visible")) {
                    jQuery(".supervisor").slideUp(300);
                }
                jQuery(".reviewer").slideDown(600);
                jQuery("#reviewer").focus();

            } else {
                if (jQuery(".reviewer").is(":visible")) {
                    jQuery(".reviewer").slideUp(300);
                }
                jQuery(".supervisor").slideDown(600);
                jQuery("#supervisor").focus();
            }
        }
    );
});


// Keep the draft in this chart, independent of sidebar requests rebuilding the session bean.
// Define even an empty value: a new chart must not inherit another tab's shared message.
var pendingEncounterMessage = encounter.message;

/*
 * The parameters the Full/Quick chart reload sends: this chart's own request parameters (the
 * chart-param meta tags), as the chart was opened.
 *
 * A chart opened on one note (the Rx paste flow sends noteId with openingNote=true) keeps that
 * note in its parameters. Once the clinician selects another note, only the editor's form
 * follows; sending the opening note again would reopen it in place of the one they are on. So
 * when the editor holds a different note, the reload asks for exactly that note instead
 * (forceNote=true), or, for a new note (id 0), for no particular note at all.
 */
function assembleMainChartParams(displayFullChart) {
    var params = "method=edit&ajaxview=ajaxView&fullChart=" + displayFullChart;
    var selected = selectedNoteInsteadOfOpening();
    document.querySelectorAll('meta[name="chart-param"]').forEach(function (param) {
        var key = param.dataset.key;
        if (selected !== null && ['noteId', 'openingNote', 'forceNote'].includes(key)) return;
        params += "&" + encodeURIComponent(key) + "=" + encodeURIComponent(param.content);
    });
    if (selected) params += "&noteId=" + encodeURIComponent(selected) + "&forceNote=true";
    return params;
}

/*
 * The note the editor holds when it is not the note the chart was opened on: its id, or '' for
 * a new note. null when the chart was not opened on a note, no editor form is on the page, or
 * the editor still holds the opening note.
 */
function selectedNoteInsteadOfOpening() {
    var opening = document.querySelector('meta[name="chart-param"][data-key="noteId"]');
    var form = document.forms && document.forms["caseManagementEntryForm"];
    if (!opening || !form || !form.noteId) return null;
    var current = String(form.noteId.value || '');
    if (current === opening.content) return null;
    return /^[1-9][0-9]{0,9}$/.test(current) ? current : '';
}

function reorderNavBarElements(idToMove, afterThisId) {
    var clone = jQuery("#" + idToMove).clone();
    jQuery("#" + idToMove).remove();
    clone.insertAfter(jQuery("#" + afterThisId));
}

function reorderNavBarElementsBefore(idToMove, beforeThisId) {
    var clone = jQuery("#" + idToMove).clone();
    jQuery("#" + idToMove).remove();
    clone.insertBefore(jQuery("#" + beforeThisId));
}

function makeElement(type, attributes) {
    var element = document.createElement(type);
    if (attributes != null) {
        for (var i in attributes) {
            element.setAttribute(i, attributes[i]);
        }
    }
    return element;
}

function insertAfter(referenceNode, newNode) {
    referenceNode.parentNode.insertBefore(newNode, referenceNode.nextSibling);
}


function addCppRow(rowNumber) {
    if (!document.getElementById("divR" + rowNumber)) {
        var newDiv = makeElement('div', {'id': 'divR' + rowNumber});

        var i1 = makeElement('div', {'id': 'divR' + rowNumber + 'I1', 'class': 'topBox'});
        var i2 = makeElement('div', {'id': 'divR' + rowNumber + 'I2', 'class': 'topBox'});
        newDiv.appendChild(i1);
        newDiv.appendChild(i2);
        var prevRow = document.getElementById("divR" + (rowNumber - 1));
        insertAfter(prevRow, newDiv);
    }
}

function removeCppRow(rowNumber) {
    jQuery("#divR" + rowNumber).remove();
}

function hideCpp(title) {
    jQuery("#" + title).remove();
}

function popColumn(url, div, params, navBar, navBarObj) {
    params = "reloadURL=" + url + "&numToDisplay=6&cmd=" + params;

    return requestNavbarColumn(url, div, params, navBar);
};

function addLeftNavDiv(name) {
    var div = document.createElement("div");
    div.className = "leftBox";
    div.style.display = "block";
    div.style.visiblity = "hidden";
    div.id = name;
    $("leftNavBar").appendChild(div);

}

function addRightNavDiv(name) {
    var div = document.createElement("div");
    div.className = "leftBox";
    div.style.display = "block";
    div.style.visiblity = "hidden";
    div.id = name;
    $("rightNavBar").appendChild(div);

}

function removeNavDiv(name) {
    var tmpEl = document.getElementById(name);
    tmpEl.parentNode.removeChild(tmpEl);
}

/*
 * A popup changed one of the chart's boxes (it calls opener.reloadNav with the box's
 * command). Every ChartSpace page open on this patient reloads the matching box (#4349):
 * they listen on the patient's carlos_chart_refresh_ channel. In ChartSpace's notes frame
 * the boxes are ChartSpace's own, so this page has no navbar box to reload itself.
 */
function reloadNav(name) {
    announceChartChange(name);
    if (chartSpaceNotesOnly) return;
    if (!name || !document.getElementById(name)) return;
    var url = jQuery("#" + name + " input[name='reloadUrl']").val();
    if (!url) return;
    popColumn(url, name, name, null, null);

}

function announceChartChange(name) {
    try {
        if (typeof BroadcastChannel !== 'function' || typeof name !== 'string') {
            return;
        }
        var chartChannel = new BroadcastChannel('carlos_chart_refresh_' + (encounter.demographic || '0'));
        chartChannel.postMessage({nav: name});
        chartChannel.close();
    } catch (e) {
        // No BroadcastChannel: ChartSpace shows the change on its next load.
    }
}

// Listen for tickler refresh broadcasts from ticklerAdd/ticklerEdit popup windows
var ticklerChannel = null;
try {
    ticklerChannel = new BroadcastChannel('carlos_tickler_refresh_' + (encounter.demographic || '0'));
    ticklerChannel.onmessage = function(event) {
        var data = event.data;
        if (data === 'refresh' || (data && data.action === 'refresh')) {
            try {
                reloadNav('tickler');
            } catch (reloadErr) {
                console.error('[newEncounterLayout] reloadNav failed:', reloadErr);
            }
        }
    };
    ticklerChannel.onmessageerror = function(event) {
        console.error('[newEncounterLayout] BroadcastChannel message deserialization error:', event);
    };
} catch (e) {
    console.warn('[newEncounterLayout] BroadcastChannel not available:', e);
}
window.addEventListener('pagehide', function(event) {
    if (!event.persisted && ticklerChannel) { ticklerChannel.close(); }
});

function addPrintOption(name, bean) {
    jQuery.ajax({
        type: 'POST',
        url: ctx + "/casemgmt/ExtPrintRegistry",
        data: {method: 'register', name: name, bean: bean},
        success: function () {
            var fieldId = "extPrint" + name;
            if (document.getElementById(fieldId)) return;
            var label = "Print " + name;
            var icon = jQuery("<img>").attr({
                alt: label,
                src: ctx + "/encounter/graphics/printer.png"
            });
            var control = jQuery("<button>").attr({
                type: "button", title: label, id: "img" + name, "aria-pressed": "false"
            }).addClass("print-section-toggle").append(icon).on("click", function () {
                return printInfo(this, fieldId);
            });
            jQuery("<tr>").append(jQuery("<td>"),
                jQuery("<td>").append(control, document.createTextNode(" " + name)))
                .insertBefore("#printDateRow");
            jQuery("<input>").attr({name: fieldId, id: fieldId, value: "false", type: "hidden"})
                .appendTo("form[name='caseManagementEntryForm']");
        },
        error: function () {
            alert("Unable to register the print option. Please contact your administrator.");
        }
    });
}


ctx = encounter.contextPath;
demographicNo = encounter.demographic;
providerNo = encounter.provider;

var socHistoryLabel = "encounter.socHistory.title";
var medHistoryLabel = "encounter.medHistory.title";
var onGoingLabel = "encounter.onGoing.title";
var remindersLabel = "encounter.reminders.title";
var oMedsLabel = "encounter.oMeds.title";
var famHistoryLabel = "encounter.famHistory.title";
var riskFactorsLabel = "encounter.riskFactors.title";

var quickChartMsg = encounter.quickChartMsg;
var fullChartMsg = encounter.fullChartMsg;
var insertTemplateError = encounter.insertTemplateError;
var unsavedNoteWarning = encounter.unsavedNoteWarning;
var sessionExpiredError = encounter.sessionExpiredError;
var filterError = encounter.filterError;
var pastObservationDateError = encounter.pastObservationDateError;
var encTimeError = encounter.encTimeError;
var encMinError = encounter.encMinError;
var assignIssueError = encounter.assignIssueError;
var assignObservationDateError = encounter.assignObservationDateError;

var encTimeMandatoryMsg = encounter.encTimeMandatoryMsg;
var encTimeMandatory = encounter.timeMandatory === 'true';

var assignEncTypeError = encounter.assignEncTypeError;
var savingNoteError = encounter.savingNoteError;
var noteLockLostError = encounter.noteLockLostError;
var changeIssueMsg = encounter.changeIssueMsg;
var closeWithoutSaveMsg = encounter.closeWithoutSaveMsg;
var pickIssueMsg = encounter.pickIssueMsg;
var assignIssueMsg = encounter.assignIssueMsg;
var updateIssueError = encounter.updateIssueErrorText;
var issueSaveError = encounter.issueSaveErrorText;
var cppSaveError = encounter.cppSaveErrorText;
var chartLoadError = encounter.chartLoadErrorText;
var issueSidebarRefreshError = encounter.issueSidebarRefreshErrorText;
var unsavedNoteMsg = encounter.unsavedNoteMsg;
var printDateMsg = encounter.printDateMsg;
var printDateOrderMsg = encounter.printDateOrderMsg;
var nothing2PrintMsg = encounter.nothing2PrintMsg;
var editUnsignedMsg = encounter.editUnsignedMsg;
var msgDraftSaved = encounter.msgDraftSaved;
var editLabel = encounter.editLabel;
var annotationLabel = encounter.annotationLabel;
month[0] = encounter.month0;
month[1] = encounter.month1;
month[2] = encounter.month2;
month[3] = encounter.month3;
month[4] = encounter.month4;
month[5] = encounter.month5;
month[6] = encounter.month6;
month[7] = encounter.month7;
month[8] = encounter.month8;
month[9] = encounter.month9;
month[10] = encounter.month10;
month[11] = encounter.month11;


// ChartSpace's notes-only frame (#4349) shows the notes alone: no sidebars and no
// preference-driven boxes. A plain boolean keeps the startup handler free of JSP tags.


// The blocking chart and CSRFGuard scripts are installed before DOM ready.
// The clinical panes can start while the remaining images are loading.
jQuery(document).ready(function () {
    viewFullChart(false);
    if (chartSpaceNotesOnly) return;
    var navBars = new navBarLoader();
    navBars.load();
    getPreferenceBasedEChart();
});

jQuery(window).on("load", function () {
    Calendar.setup({
        inputField: "printStartDate",
        ifFormat: "%d-%b-%Y",
        showsTime: false,
        button: "printStartDate_cal",
        singleClick: true,
        step: 1
    });
    Calendar.setup({
        inputField: "printEndDate",
        ifFormat: "%d-%b-%Y",
        showsTime: false,
        button: "printEndDate_cal",
        singleClick: true,
        step: 1
    });

    if (encounter.dateError) alert(encounter.dateError);
});

/*
 * Show and hide CPP categories according to user preferences, and display Social History, Medical History, Ongoing Concerns, and Reminders at user-specified positions
 */
function getPreferenceBasedEChart() {
    const isCppPreferencesEnabled = encounter.enable;
    if (isCppPreferencesEnabled !== 'on') {
        showIssueNotes();
        return;
    }

    const socialHxPosition = encounter.socialHxPosition;
    const medicalHxPosition = encounter.medicalHxPosition;
    const ongoingConcernsPosition = encounter.ongoingConcernsPosition;
    const remindersPosition = encounter.remindersPosition;
    showCustomIssueNotes(socialHxPosition, medicalHxPosition, ongoingConcernsPosition, remindersPosition);

    const preventionsDisplay = encounter.preventionsDisplay;
    const dxRegistryDisplay = encounter.dxRegistryDisplay;
    const formsDisplay = encounter.formsDisplay;
    const eformsDisplay = encounter.eformsDisplay;
    const documentsDisplay = encounter.documentsDisplay;
    const labsDisplay = encounter.labsDisplay;
    const measurementsDisplay = encounter.measurementsDisplay;
    const consultationsDisplay = encounter.consultationsDisplay;
    const hrmDisplay = encounter.hrmDisplay;

    const allergiesDisplay = encounter.allergiesDisplay;
    const medicationsDisplay = encounter.medicationsDisplay;
    const otherMedsDisplay = encounter.otherMedsDisplay;
    const riskFactorsDisplay = encounter.riskFactorsDisplay;
    const familyHxDisplay = encounter.familyHxDisplay;
    const unresolvedIssuesDisplay = encounter.unresolvedIssuesDisplay;
    const resolvedIssuesDisplay = encounter.resolvedIssuesDisplay;
    const episodesDisplay = encounter.episodesDisplay;

    // If any display variable is empty, it means that the corresponding cpp is hidden
    if (!preventionsDisplay) {
        hideCpp('preventions');
    }
    if (!dxRegistryDisplay) {
        hideCpp('Dx');
    }
    if (!formsDisplay) {
        hideCpp('forms');
    }
    if (!eformsDisplay) {
        hideCpp('eforms');
    }
    if (!documentsDisplay) {
        hideCpp('docs');
    }
    if (!labsDisplay) {
        hideCpp('labs');
    }
    if (!measurementsDisplay) {
        hideCpp('measurements');
    }
    if (!consultationsDisplay) {
        hideCpp('consultation');
    }
    if (!hrmDisplay) {
        hideCpp('HRM');
    }

    if (!allergiesDisplay) {
        hideCpp('allergies');
    }
    if (!medicationsDisplay) {
        hideCpp('Rx');
    }
    if (!otherMedsDisplay) {
        hideCpp('OMeds');
    }
    if (!riskFactorsDisplay) {
        hideCpp('RiskFactors');
    }
    if (!familyHxDisplay) {
        hideCpp('FamHistory');
    }
    if (!unresolvedIssuesDisplay) {
        hideCpp('unresolvedIssues');
    }
    if (!resolvedIssuesDisplay) {
        hideCpp('resolvedIssues');
    }
    if (!episodesDisplay) {
        hideCpp('episode');
    }
}

function doscroll() {
    let bodyScroll = document.body.scrollHeight + 99999;
    window.scrollTo(0, bodyScroll);
}
