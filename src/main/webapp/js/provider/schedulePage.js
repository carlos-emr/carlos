/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/schedulePage.js.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

var carlosScheduleCfg = window.carlosSchedulePageConfig;
if (!carlosScheduleCfg) {
    var carlosScheduleRoot = document.getElementById('scheduleDayRoot');
    carlosScheduleCfg = carlosScheduleRoot && carlosScheduleRoot.dataset.scheduleConfig
        ? JSON.parse(carlosScheduleRoot.dataset.scheduleConfig) : {};
}
var scheduleContextPath = carlosScheduleCfg.contextPath || '';

function storeApptNo(apptNo) {
var url = scheduleContextPath + "/provider/ViewStoreApptInSession";
var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
var csrfToken = csrfEl ? csrfEl.value : '';
fetch(url, {
    method: 'POST',
    credentials: 'same-origin',
    headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'X-Requested-With': 'XMLHttpRequest',
        'CSRF-TOKEN': csrfToken
    },
    body: 'appointment_no=' + encodeURIComponent(apptNo)
}).then(function (response) {
    // Read the (empty) answer: a response nobody reads is abandoned by the browser and reported as
    // a failed request.
    return response.text();
}).catch(function () {
    // Best effort, as before: without it the patient's chart just names no current visit.
});
}

function getElementsByClass(searchClass,node,tag) {
var classElements = new Array();
if ( node == null )
node = document;
if ( tag == null )
tag = '*';
var els = document.getElementsByTagName(tag);
var elsLen = els.length;
var pattern = new RegExp("(^|\\s)"+searchClass+"(\\s|$)");
for (i = 0, j = 0; i < elsLen; i++) {
if ( pattern.test(els[i].className) ) {
classElements[j] = els[i];
j++;
}
}
return classElements;
}

document.addEventListener('DOMContentLoaded', function() {
    setDefaultReasonView();
    initCancelledVisibility();
});

// Toggle Cancelled Appointments Visibility
// Toggles .Cancelled elements and saves state to localStorage
function toggleCancelled() {
    const cancelledElements = document.querySelectorAll('.Cancelled');
    const toggleBtn = document.getElementById('toggleCancelledBtn');
    const eyeIcon = document.getElementById('toggleCancelledIcon');
    let isHidden = false;

    cancelledElements.forEach(function(el) {
        if (el.classList.contains('hideCancelled')) {
            el.classList.remove('hideCancelled');
            el.style.display = '';
        } else {
            el.classList.add('hideCancelled');
            el.style.display = 'none';
            isHidden = true;
        }
    });

    // Toggle icon appearance and title from data attributes
    if (eyeIcon && toggleBtn) {
        if (isHidden) {
            eyeIcon.classList.add('cancelled-hidden');
            toggleBtn.title = toggleBtn.dataset.titleShow;
        } else {
            eyeIcon.classList.remove('cancelled-hidden');
            toggleBtn.title = toggleBtn.dataset.titleHide;
        }
    }

    try {
        localStorage.setItem('hideCancelled', isHidden ? 'true' : 'false');
    } catch (e) {
        // localStorage may be unavailable (e.g., private browsing); ignore
    }
}

// Initialize cancelled appointments visibility on page load
function initCancelledVisibility() {
    let hideState = false;
    try {
        hideState = localStorage.getItem('hideCancelled') === 'true';
    } catch (e) {
        // localStorage may be unavailable; fall back to default visibility
        hideState = false;
    }

    if (hideState) {
        const cancelledElements = document.querySelectorAll('.Cancelled');
        const toggleBtn = document.getElementById('toggleCancelledBtn');
        const eyeIcon = document.getElementById('toggleCancelledIcon');

        cancelledElements.forEach(function(el) {
            el.classList.add('hideCancelled');
            el.style.display = 'none';
        });

        if (eyeIcon && toggleBtn) {
            eyeIcon.classList.add('cancelled-hidden');
            toggleBtn.title = toggleBtn.dataset.titleShow;
        }
    }
}

// Quick Date Navigation
// Jumps forward or backward by weeks/months
var qsParm = {};

function initializeQSArray() {
    qsParm['year'] = null;
    qsParm['month'] = null;
    qsParm['day'] = null;
    qsParm['view'] = null;
    qsParm['scheduleView'] = null;
    qsParm['curProvider'] = null;
    qsParm['curProviderName'] = null;
    qsParm['displaymode'] = null;
    qsParm['dboperation'] = null;
    qsParm['viewall'] = null;
    qsParm['provider_no'] = null;
    qsParm['weekView'] = null;
    qsParm['site'] = null;
}

function getQSValues() {
    var query = window.location.search.substring(1);
    var parms = query.split('&');
    for (var i = 0; i < parms.length; i++) {
        var pos = parms[i].indexOf('=');
        if (pos > 0) {
            var key = parms[i].substring(0, pos);
            var val = parms[i].substring(pos + 1);
            qsParm[key] = decodeURIComponent(val.replace(/\+/g, ' '));
        }
    }
}

function getMonthNumber(month) {
    return month + 1;
}

function DateAdd(itemType, dateToWorkOn, valueToBeAdded) {
    switch (itemType) {
        case 'd':
            dateToWorkOn.setDate(dateToWorkOn.getDate() + valueToBeAdded);
            break;
        case 'w':
            dateToWorkOn.setDate(dateToWorkOn.getDate() + (valueToBeAdded * 7));
            break;
        case 'm':
            dateToWorkOn.setMonth(dateToWorkOn.getMonth() + parseInt(valueToBeAdded));
            break;
        case 'y':
            dateToWorkOn.setFullYear(dateToWorkOn.getFullYear() + valueToBeAdded);
            break;
    }
    return dateToWorkOn;
}

function getLocation(id, multiplier) {
    // Parse and validate multiplier
    multiplier = parseInt(multiplier, 10);
    if (isNaN(multiplier) || multiplier < 1 || multiplier > 99) {
        alert(carlosScheduleCfg.multiplierErrorMsg || '');
        return;
    }

    initializeQSArray();
    getQSValues();

    // Jump from the date the day sheet shows. A day sheet reached by the month view's Go (a POST) or by
    // a bare providercontrol URL carries no date in its URL, and reading the URL alone started every
    // jump from 30 November 1899 (#6945).
    var shownDate = document.getElementById('scheduleCurrentDate');
    var shownParts = shownDate ? /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(shownDate.value) : null;
    var dateSelected = shownParts
        ? new Date(parseInt(shownParts[1], 10), parseInt(shownParts[2], 10) - 1, parseInt(shownParts[3], 10))
        : new Date(qsParm['year'], qsParm['month'] - 1, qsParm['day']);
    if (!shownParts && (!qsParm['year'] || isNaN(dateSelected.getTime()))) {
        dateSelected = new Date();
    }
    var itemType, valueToAdd;

    switch (id) {
        case 'dayForward':
            itemType = 'd';
            valueToAdd = multiplier;
            break;
        case 'dayBackward':
            itemType = 'd';
            valueToAdd = -1 * multiplier;
            break;
        case 'weekBackward':
            itemType = 'w';
            valueToAdd = -1 * multiplier;
            break;
        case 'weekForward':
            itemType = 'w';
            valueToAdd = multiplier;
            break;
        case 'monthBackward':
            itemType = 'm';
            valueToAdd = -1 * multiplier;
            break;
        case 'monthForward':
            itemType = 'm';
            valueToAdd = multiplier;
            break;
    }

    var dateDestination = DateAdd(itemType, dateSelected, valueToAdd);

    var destination = scheduleContextPath + '/provider/providercontrol?year=' + dateDestination.getFullYear()
        + '&month=' + getMonthNumber(dateDestination.getMonth())
        + '&day=' + dateDestination.getDate()
        + '&view=' + encodeURIComponent(qsParm['view'] || '0')
        + '&displaymode=' + encodeURIComponent(qsParm['displaymode'] || 'day')
        + '&dboperation=' + encodeURIComponent(qsParm['dboperation'] || 'searchappointmentday')
        + '&viewall=' + encodeURIComponent(qsParm['viewall'] || '0');

    if (qsParm['scheduleView'] === 'legacy' && (qsParm['view'] === '1' || qsParm['weekView'] === 'true')) {
        destination += '&scheduleView=legacy';
    }
    if (qsParm['curProvider']) {
        destination += '&curProvider=' + encodeURIComponent(qsParm['curProvider']);
    }
    if (qsParm['curProviderName']) {
        destination += '&curProviderName=' + encodeURIComponent(qsParm['curProviderName']);
    }
    if (qsParm['provider_no']) {
        destination += '&provider_no=' + encodeURIComponent(qsParm['provider_no']);
    }
    if (qsParm['weekView'] === 'true') {
        destination += '&weekView=true';
    }
    // A multisite schedule names its site in the URL; the jump keeps it (#6945).
    if (qsParm['site']) {
        destination += '&site=' + encodeURIComponent(qsParm['site']);
    }

    window.location = destination;
}

function setDefaultReasonView() {
    const hideReasonEl = document.getElementById("hideReason");
    const currentDefault = hideReasonEl ? hideReasonEl.value : "false";

    // True to show the reason. Default is to hide.
    // Apply default tooltip state to all providers (before per-provider overrides)
    const showReasonDefault = (currentDefault === "true");
    if (showReasonDefault) {
        // Remove hideReason class from all spans
        document.querySelectorAll("span.hideReason").forEach(function(el) {
            el.classList.remove("hideReason");
        });
    } else {
        // If default is to hide, also hide reason from all tooltips initially
        document.querySelectorAll(".appt-reason-tooltip").forEach(function(el) {
            const titleShort = el.dataset.titleShort;
            if (titleShort) {
                el.setAttribute("title", titleShort);
            }
        });
    }

    // Toggle reason views for each of the provider preferences.
    for (let i = 0; i < localStorage.length; i++) {
        const key = localStorage.key(i);
        const value = localStorage.getItem(key);

        // Keys are stored as "reason_<providerNo>" but used as CSS selectors ".reason_<providerNo>"
        if (key.startsWith("reason_")) {
            const selector = "." + key;
            const providerNo = key.substring(7); // Extract provider number from "reason_<providerNo>"

            // If true show the reason. If false hide the reason
            document.querySelectorAll(selector).forEach(function(el) {
                if (value === "false") {
                    el.classList.add("hideReason");
                }
                if (value === "true") {
                    el.classList.remove("hideReason");
                }
            });

            // Update tooltips based on stored preference
            const showReason = (value === "true");
            updateTooltipsForProvider(providerNo, showReason);
        }
    }

    // Hide all elements with hideReason class
    document.querySelectorAll(".hideReason").forEach(function(el) {
        el.style.display = "none";
    });
}

function toggleReason(event, providerNo) {
    event.preventDefault();
    const selector = ".reason_" + providerNo;
    const elements = document.querySelectorAll(selector);
    let isVisible = false;

    elements.forEach(function(el) {
        // Toggle visibility
        if (el.style.display === "none" || el.classList.contains("hideReason")) {
            el.style.display = "";
            el.classList.remove("hideReason");
            isVisible = true;
        } else {
            el.style.display = "none";
            isVisible = false;
        }
    });

    const storageKey = "reason_" + providerNo;
    localStorage.setItem(storageKey, isVisible);

    // Update tooltips for this provider's appointments to respect privacy toggle
    updateTooltipsForProvider(providerNo, isVisible);
}

/**
 * Updates the tooltip (title attribute) for all appointments of a given provider
 * to show or hide reason/notes based on the visibility flag.
 *
 * @param providerNo the provider number
 * @param showReason true to show full tooltip with reason/notes, false to hide them
 */
function updateTooltipsForProvider(providerNo, showReason) {
    const selector = ".appt-tooltip-provider-" + providerNo;
    document.querySelectorAll(selector).forEach(function(el) {
        const titleAttr = showReason ? el.dataset.titleFull : el.dataset.titleShort;
        if (titleAttr) {
            el.setAttribute("title", titleAttr);
        }
    });
}


function confirmPopupPage(height, width, queryString, doConfirm, allowDay, allowWeek){
if (doConfirm == "Yes") {
if (confirm(carlosScheduleCfg.confirmBookingMsg || '')){
popupPage(height, width, queryString);
}
}
else if (doConfirm == "Day"){
if (allowDay == "No") {
alert(carlosScheduleCfg.sameDayMsg || '');
}
else {
popupPage(height, width, queryString);
}
}
else if (doConfirm == "Wk"){
if (allowWeek == "No") {
alert(carlosScheduleCfg.sameWeekMsg || '');
}
else {
popupPage2(queryString, 'appointment', height, width);
}
}
else if( doConfirm == "Onc" ) {
if( allowDay == "No" ) {
if( confirm(carlosScheduleCfg.confirmOnCallMsg || '') ) {
popupPage(height, width, queryString);
}
}
else {
popupPage2(queryString, 'appointment', height, width);
}
}
else {
popupPage2(queryString, 'appointment', height, width);
}
}

var openEncounterInTab = Boolean(carlosScheduleCfg.openEncounterInTab);
var scheduleNavigationMode = carlosScheduleCfg.scheduleNavigationMode || 'popup';

function normalizeScheduleNavigationMode(mode) {
if (mode === 'tab' || mode === 'focused') {
return mode;
}
return 'popup';
}

function applyScheduleNavigationPreference(mode) {
scheduleNavigationMode = normalizeScheduleNavigationMode(mode);
openEncounterInTab = scheduleNavigationMode === 'tab';
}

function handleScheduleNavigationPreferenceMessage(message) {
if (message && message.mode) {
applyScheduleNavigationPreference(message.mode);
}
}

try {
var scheduleNavigationPreferenceChannel = new BroadcastChannel('carlos_schedule_navigation_mode');
scheduleNavigationPreferenceChannel.onmessage = function(event) {
handleScheduleNavigationPreferenceMessage(event.data);
};
} catch(e) { /* BroadcastChannel not supported */ }

try {
window.addEventListener('storage', function(event) {
if (event.key !== 'carlos_schedule_navigation_mode' || !event.newValue) {
return;
}
try {
handleScheduleNavigationPreferenceMessage(JSON.parse(event.newValue));
} catch(e) {}
});
} catch(e) {}

function appendQueryParam(url, key, value) {
var parts = String(url).split('#');
var base = parts[0];
var fragment = parts.length > 1 ? '#' + parts.slice(1).join('#') : '';
var joiner = base.indexOf('?') === -1 ? '?' : '&';
return base + joiner + encodeURIComponent(key) + '=' + encodeURIComponent(value) + fragment;
}

function openScheduleSection(url, popupAction, clickEvent) {
var usesScheduleShell = scheduleNavigationMode === 'focused' || scheduleNavigationMode === 'tab';
var targetUrl = usesScheduleShell ? appendQueryParam(url, 'scheduleNav', '1') : url;
if (scheduleNavigationMode === 'focused' && !(clickEvent && clickEvent.altKey)) {
window.location.href = targetUrl;
return false;
}
if (scheduleNavigationMode === 'focused' && clickEvent && clickEvent.altKey && typeof popupTab === 'function') {
// Alt-click gives power users a tab without the schedule shell while keeping the default focused flow simple.
popupTab(url);
return false;
}
if (typeof popupAction === 'function') {
popupAction(targetUrl);
}
return false;
}

function setfocus() {
this.focus();
}

function popupPage(vheight,vwidth,varpage) {
var page = "" + varpage;
if (openEncounterInTab && !isForceWindowUrl(page)) { return popupTab(page); }
windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
var popup=window.open(page, carlosScheduleCfg.apptProviderWindowName || '', windowprops);
if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}

function popUpEncounter(vheight,vwidth,varpage) {
var page = "" + varpage;
if (openEncounterInTab && !isForceWindowUrl(page)) { return popupTab(page); }
windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
var popup=window.open(page, "Encounter", windowprops);

if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}

function showPasswordExpiryWarning(){
if (!carlosScheduleCfg.expiredDays) {
return;
}
var warningId = "password-expiry-warning";
if (document.getElementById(warningId)) {
return;
}
var warning = document.createElement("div");
warning.id = warningId;
warning.className = "alert alert-warning d-flex align-items-center justify-content-between gap-2 m-2";
warning.setAttribute("role", "alert");
var warningText = document.createElement("span");
warningText.textContent = carlosScheduleCfg.accountExpiringWithDaysMsg || '';
var changePasswordLink = document.createElement("a");
changePasswordLink.className = "btn btn-sm btn-warning";
changePasswordLink.href = scheduleContextPath + "/provider/ViewProviderChangePassword";
changePasswordLink.textContent = carlosScheduleCfg.changePasswordLabel || '';
warning.appendChild(warningText);
warning.appendChild(changePasswordLink);
document.body.insertBefore(warning, document.body.firstChild);
}

function popupPageOfChangePassword() {
    showPasswordExpiryWarning();
}

function popupInboxManager(varpage, height = 700, width = 1215) {
var page = "" + varpage;
if (openEncounterInTab && !isForceWindowUrl(page)) { return popupTab(page); }
var windowname="apptProviderInbox";
    windowprops = "height=" + height + ",width=" + width + ",location=no,"
+ "scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=10,left=0";
var popup = window.open(page, windowname, windowprops);
if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}

function popupPage2(varpage, windowname, vheight, vwidth) {
// Provide default values for windowname, vheight, and vwidth incase popupPage2
// is called with only 1 or 2 arguments (must always specify varpage)
windowname = typeof(windowname)!= 'undefined' ? windowname : 'apptProviderSearch';
vheight = typeof(vheight) != 'undefined' ? vheight : '700px';
vwidth = typeof(vwidth) != 'undefined' ? vwidth : '1024px';
var page = "" + varpage;
if (openEncounterInTab && !isForceWindowUrl(page)) { return popupTab(page); }
windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
var popup = window.open(page, windowname, windowprops);
if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}

// messenger code block
function popupOscarRx(vheight,vwidth,varpage) {
var page = varpage;
if (openEncounterInTab && !isForceWindowUrl(page)) { return popupTab(page); }
windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
var popup=window.open(varpage, (carlosScheduleCfg.oscarRxWindowPrefix || '') + "_appt", windowprops);
if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}

function popupWithApptNo(vheight,vwidth,varpage,name,apptNo) {
if (apptNo) storeApptNo(apptNo);
if (name=='master')
popup(vheight,vwidth,varpage,name);
else if (name=='encounter') {
if (openEncounterInTab) {
popupTab(varpage);
} else {
popup(vheight, vwidth, varpage, name);
}
}
else
popupOscarRx(vheight,vwidth,varpage);
}


function refresh() {
document.location.reload();
}

// Listen for refresh requests from billing pages opened in tabs.
// popupTab() (Oscar.js) sets opener=null for security, so opener.refresh() fails.
// Producers: BillingEntryController and ClaimUnbillController (Ontario), BcClaimUnbillController (BC).
// Channel name 'carlos_schedule_refresh' must match across all producers.
try {
    var scheduleRefreshChannel = new BroadcastChannel('carlos_schedule_refresh');
    scheduleRefreshChannel.onmessage = function() { refresh(); };
} catch(e) { /* BroadcastChannel not supported */ }

function refresh1() {
var u = self.location.href;
if(u.lastIndexOf("view=1") > 0) {
self.location.href = u.substring(0,u.lastIndexOf("view=1")) + "view=0" + u.substring(u.lastIndexOf("view=1")+6);
} else {
document.location.reload();
}
}

var onUnbilledConfirmMessage = carlosScheduleCfg.onUnbilledConfirmMessage || '';
function onUnbilled(url) {
if(confirm(onUnbilledConfirmMessage)) {
var targetWindow = 'unbilled';
var popupHeight = 700;
var popupWidth = 720;
var windowProps = "height="+popupHeight+",width="+popupWidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
var existingFormCount = document.body ? document.body.getElementsByTagName('form').length : 0;
var popup = null;
if (openEncounterInTab && !isForceWindowUrl(url)) {
targetWindow = '_blank';
} else {
popup = window.open('', targetWindow, windowProps);
}
postViaForm(url, targetWindow);
window.setTimeout(function() {
if (!document.body) {
return;
}
var forms = document.body.getElementsByTagName('form');
while (forms.length > existingFormCount) {
var generatedForm = forms[forms.length - 1];
if (generatedForm == null) {
break;
}
if (generatedForm.parentNode != null) {
generatedForm.parentNode.removeChild(generatedForm);
} else if (typeof generatedForm.remove === 'function') {
generatedForm.remove();
} else {
break;
}
}
}, 0);
if (popup != null) {
if (popup.opener == null) {
popup.opener = self;
}
popup.focus();
}
}
}

function onUpdatebill(url) {
popupPage(700,720, url);
}

// Refresh password expiry notice and tab alerts on schedule load
function load() {
showPasswordExpiryWarning();
refreshAllTabAlerts();
}

function IsPopupBlocker() {
var oWin = window.open("","testpopupblocker","width=100,height=50,top=5000,left=5000");
if (oWin==null || typeof(oWin)=="undefined") {
return true;
} else {
oWin.close();
return false;
}
}

// Refresh tab alerts
function refreshAllTabAlerts() {
refreshTabAlerts("oscar_new_lab");
refreshTabAlerts("oscar_new_msg");
refreshTabAlerts("oscar_new_tickler");
refreshTabAlerts("oscar_aged_consults");
refreshTabAlerts("oscar_scratch");
}

function callRefreshTabAlerts(id) {
setTimeout(function() { refreshTabAlerts(id); }, 10);
}

function refreshTabAlerts(id) {
// Only tabs the day view rendered for this role are refreshed; the server refuses a hidden
// tab's count (#2689), so polling one is a wasted 403.
if (!document.getElementById(id)) {
return;
}
var url = scheduleContextPath + "/provider/ViewTabAlertsRefresh";
var pars = "id=" + id;
jQuery.ajax({
url: url,
type: "get",
dataType: "html",
data: pars,
success: function(returnData){
jQuery("#" + id).html(returnData);
},
error: function(e){
console.log(e);
}
});
}

function refreshSameLoc(mypage) {
var X = (window.pageXOffset?window.pageXOffset:window.document.body.scrollLeft);
var Y = (window.pageYOffset?window.pageYOffset:window.document.body.scrollTop);
window.location.href = mypage + "&x=" + X + "&y=" + Y;
}

/**
 * Converts a URL with query parameters into a POST form submission.
 * Parses the query string into hidden form fields and submits via POST.
 * Also appends current scroll position (x, y) to preserve scroll state
 * across schedule page navigations.
 * @param {string} url - Full URL with optional query string (e.g., "page.jsp?key=val")
 * @param {string} [targetWindow] - Optional form target window name
 */
function postViaForm(url, targetWindow) {
var parts = url.split('?');
var form = document.createElement('form');
form.method = 'post';
form.action = parts[0];
if (targetWindow) { form.target = targetWindow; }
if (parts.length > 1) {
    var pairs = parts[1].split('&');
    for (var i = 0; i < pairs.length; i++) {
        if (!pairs[i]) { continue; }
        var kv = pairs[i].split('=');
        var input = document.createElement('input');
        input.type = 'hidden';
        input.name = decodeURIComponent(kv[0]);
        input.value = kv.length > 1 ? decodeURIComponent(kv.slice(1).join('=')) : '';
        form.appendChild(input);
    }
}
var X = (window.pageXOffset?window.pageXOffset:window.document.body.scrollLeft);
var Y = (window.pageYOffset?window.pageYOffset:window.document.body.scrollTop);
var xi = document.createElement('input');
xi.type = 'hidden'; xi.name = 'x'; xi.value = X;
form.appendChild(xi);
var yi = document.createElement('input');
yi.type = 'hidden'; yi.name = 'y'; yi.value = Y;
form.appendChild(yi);
// Inject CSRF token from an existing form (CSRFGuard injects into DOM forms at page load)
var csrfInput = document.querySelector('input[name="CSRF-TOKEN"]');
if (csrfInput) {
    var csrfHidden = document.createElement('input');
    csrfHidden.type = 'hidden';
    csrfHidden.name = csrfInput.name;
    csrfHidden.value = csrfInput.value;
    form.appendChild(csrfHidden);
}
document.body.appendChild(form);
form.submit();
}

var apptStatusUpdateErrorMessage = carlosScheduleCfg.statusUpdateErrorMessage || '';
var apptStatusUpdateInFlight = false;
/**
 * Updates an appointment status in place via an AJAX POST instead of a
 * full-page form submission. This keeps the schedule visible (avoiding the
 * blank white page that a full-page POST/redirect causes), shows a busy
 * cursor while the update is in flight, and on success navigates to the
 * refreshed day view using a history-replacing GET so browser Back does not
 * appear to replay the status transition. Falls back to the full-page
 * postViaForm helper when the Fetch API is unavailable.
 * @param {string} url - address of provider/AddStatus with query parameters
 */
function updateApptStatus(url) {
if (apptStatusUpdateInFlight) {
    return false;
}
if (typeof window.fetch !== 'function') {
    apptStatusUpdateInFlight = true;
    postViaForm(url);
    return false;
}
var parts = url.split('?');
var body = new URLSearchParams();
if (parts.length > 1) {
    var pairs = parts[1].split('&');
    for (var i = 0; i < pairs.length; i++) {
        if (!pairs[i]) { continue; }
        var kv = pairs[i].split('=');
        var name = decodeURIComponent(kv[0].replace(/\+/g, ' '));
        var value = kv.length > 1 ? decodeURIComponent(kv.slice(1).join('=').replace(/\+/g, ' ')) : '';
        body.append(name, value);
    }
}
var X = (window.pageXOffset?window.pageXOffset:window.document.body.scrollLeft);
var Y = (window.pageYOffset?window.pageYOffset:window.document.body.scrollTop);
body.append('x', X);
body.append('y', Y);
// Inject CSRF token from an existing form (CSRFGuard injects into DOM forms at page load)
var csrfInput = document.querySelector('input[name="CSRF-TOKEN"]');
if (!csrfInput || !csrfInput.value) {
    console.error(new Error('CSRF token unavailable'));
    alert(apptStatusUpdateErrorMessage);
    return false;
}
body.append(csrfInput.name, csrfInput.value);
var previousCursor = document.body.style.cursor;
document.body.style.cursor = 'wait';
apptStatusUpdateInFlight = true;
fetch(parts[0], {
    method: 'post',
    headers: {
        'X-Requested-With': 'XMLHttpRequest',
        'CSRF-TOKEN': csrfInput.value
    },
    body: body,
    credentials: 'same-origin'
}).then(function(response){
    if (!response.ok) { throw new Error('HTTP ' + response.status); }
    return response.text();
}).then(function(target){
    target = (target || '').trim();
    if (target) {
        window.location.replace(target);
    } else {
        throw new Error('empty response');
    }
}).catch(function(e){
    apptStatusUpdateInFlight = false;
    document.body.style.cursor = previousCursor;
    console.error(e);
    alert(apptStatusUpdateErrorMessage);
});
return false;
}

function scrollOnLoad() {
var X = getParameter("x");
var Y = getParameter("y");
if(X!=null && Y!=null) {
window.scrollTo(parseInt(X),parseInt(Y));
}
}

function getParameter(paramName) {
var searchString = window.location.search.substring(1);
var i,val;
var params = searchString.split("&");

for (i=0;i<params.length;i++) {
val = params[i].split("=");
if (val[0] == paramName) {
return val[1];
}
}
return null;
}
