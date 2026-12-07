<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    ticklerAdd.jsp - Add a new tickler reminder

    Purpose:
    Provides a form for creating new tickler reminders for a patient, with support
    for quick-pick date selection, suggested text templates, and optional write-to-encounter.

    Features:
    - Accumulative quick-pick date selector (years, months, weeks, days offset)
    - Suggested text templates for common tickler messages
    - Write-to-encounter option for chart documentation
    - Multisite and CAISI program provider assignment support
    - Patient demographic search and selection
    - Form submission via hidden iframe ('ticklerSubmitFrame') to allow post-submit
      window manipulation. The iframe.onload callback reads a server-side success
      marker, then drives the opener refresh and window close. On success, broadcasts
      to BroadcastChannel('carlos_tickler_refresh_' + demographicNo) so ticklerMain.jsp and
      newEncounterLayout.jsp for the same patient can reload without a full page refresh.
      It also posts to 'carlos_tickler_refresh_all', the channel the provider-wide task
      list listens on (#4993).

    Parameters:
    - demographic_no:       Patient demographic number. Ignored when ForwardDemographicTickler2Action
                            set PATIENT_DROPPED_FOR_DOCUMENT (the forwarding document is not that
                            patient's, #4839); the form then asks for a patient.
    - ticklerMessage:       Optional suggested text for the Reminder Message box. The opener only
                            seeds the box (for example the Consultations list's overdue follow-up,
                            #4999); nothing is created until the clinician presses Save.
    - xml_appointment_date: Initial service/appointment date (YYYY-MM-DD)
    - taskTo:               Default task assignee provider number
    - priority:             Tickler priority (High/Normal/Low)
    - parentAjaxId:         Encounter navbar element ID for update notification
    - updateParent:         Whether to update the parent encounter window (true/false)
    - recall:               If present, intended to mark this as a recall tickler.
                            NOTE: This parameter is currently read but not yet
                            propagated to the tickler model. See DbTicklerAdd2Action.
    - docType:              Optional legacy forward-from-document type (DOC, HRM or a lab
                            source); folded into the picker selection of that type
    - docId:                Optional legacy forward-from-document ID
    - docNo/labNo/eFormNo/hrmNo/formNo + attachmentsSubmitted:
                            Picker selections (ticklerAttachmentsPanel.jspf), see #3984

    @since CARLOS EMR 2026
--%>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.PatientReadAccess" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Site" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="java.util.ArrayList" %>
<%@ page import="java.util.Calendar" %>
<%@ page import="java.util.Collections" %>
<%@ page import="java.util.GregorianCalendar" %>
<%@ page import="java.util.Iterator" %>
<%@ page import="java.util.List" %>
<%@ page import="java.util.Objects" %>
<%@ page import="java.util.Set" %>

<%@ page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData" %>
<%@ page import="io.github.carlos_emr.carlos.tickler.pageUtil.ForwardDemographicTickler2Action" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_tickler" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_tickler");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    String user_no = (String) session.getAttribute("user");
    int nItems = 0;
    String strLimit1 = "0";
    String strLimit2 = "5";
    if (request.getParameter("limit1") != null) strLimit1 = request.getParameter("limit1");
    if (request.getParameter("limit2") != null) strLimit2 = request.getParameter("limit2");
    boolean bFirstDisp = true; //this is the first time to display the window
    if (request.getParameter("bFirstDisp") != null) bFirstDisp = (request.getParameter("bFirstDisp")).equals("true");
    String ChartNo;
    String demoMRP = "";
    String demoName = request.getParameter("name");
    String defaultTaskAssignee = "";

    // A document forward whose document is not this patient's drops the patient (#4839).
    boolean patientDroppedForDocument = Boolean.TRUE.equals(
            request.getAttribute(ForwardDemographicTickler2Action.PATIENT_DROPPED_FOR_DOCUMENT));
    String requestDemographicNo = null;
    if (!patientDroppedForDocument) {
        // The legacy forward action also reaches this JSP. Resolve the same actual patient
        // before any demographic lookup; blank/0 forms have no patient to authorize or load.
        try {
            requestDemographicNo = PatientReadAccess.authorizedOptionalPatient(request,
                    SpringUtils.getBean(SecurityInfoManager.class), LoggedInInfo.getLoggedInInfoFromSession(request),
                    "_tickler", SecurityInfoManager.WRITE);
        } catch (IllegalArgumentException invalid) {
            response.setStatus(400);
            return;
        }
    }

    // Text the opener suggests for the task. It only seeds the Reminder Message box, where it is
    // HTML-encoded, and the clinician reviews it before Save.
    String suggestedMessage = Objects.toString(request.getParameter("ticklerMessage"), "");

    DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    Demographic demographic = requestDemographicNo == null ? null : demographicDao.getDemographic(requestDemographicNo);
    if (demographic != null) {
        demoName = demographic.getFormattedName();
        demoMRP = demographic.getProviderNo();
        bFirstDisp = false;
    }

    if (demoName == null) {
        demoName = "";
    }

    Boolean writeToEncounter = false;
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String parentAjaxId;
    if (request.getParameter("parentAjaxId") != null)
        parentAjaxId = request.getParameter("parentAjaxId");
    else
        parentAjaxId = "";

    String updateParent;
    if (request.getParameter("updateParent") != null)
        updateParent = request.getParameter("updateParent");
    else
        updateParent = "true";

    boolean recall = false;
    String taskTo = user_no; //default current user
    String priority = "Normal";
    if (request.getParameter("taskTo") != null) taskTo = request.getParameter("taskTo");
    if (request.getParameter("priority") != null) priority = request.getParameter("priority");
    if (request.getParameter("ticklerDraftPriority") != null) priority = request.getParameter("ticklerDraftPriority");
    if (request.getParameter("recall") != null) recall = true;

    UserPropertyDAO propertyDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
    UserProperty prop = propertyDao.getProp(user_no, "tickler_task_assignee");

    //don't over ride taskTo query param
    if (request.getParameter("taskTo") == null) {

        if (prop != null) {
            defaultTaskAssignee = prop.getValue();
            if (!defaultTaskAssignee.equals("mrp")) {
                taskTo = defaultTaskAssignee;
            } else if (defaultTaskAssignee.equals("mrp")) {
                taskTo = demoMRP;
            }
        }

    }
%>

<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    List<Provider> activeTaskProviders = providerDao.getActiveProviders();
    String requestedTaskAssignee = taskTo;
    boolean unavailableTaskAssignee = activeTaskProviders.stream()
            .noneMatch(provider -> Objects.equals(provider.getProviderNo(), requestedTaskAssignee));
    if (unavailableTaskAssignee) taskTo = "";
%>

<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
%><%
    String xml_vdate = request.getParameter("xml_vdate") == null ? "" : request.getParameter("xml_vdate");
    // Draft transport uses distinct names so it cannot shadow the visible form controls.
    String initialDate = request.getParameter("ticklerDraftDate");
    if (initialDate == null) initialDate = request.getParameter("xml_appointment_date");
    String xml_appointment_date = initialDate == null ? MyDateFormat.getMysqlStandardDate(curYear, curMonth, curDay) : initialDate;
%>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="tickler.ticklerAdd.title"/></title>

        <%
            java.util.ResourceBundle oscarBundle = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
            // Keep submitted priority identities stable while retaining legacy localized opener values.
            for (String stablePriority : new String[]{"High", "Normal", "Low"}) {
                if (priority.equalsIgnoreCase(stablePriority) || priority.equals(oscarBundle.getString(
                        "tickler.ticklerMain.priority." + stablePriority.toLowerCase(java.util.Locale.ROOT)))) {
                    priority = stablePriority;
                    break;
                }
            }
            if (!java.util.Arrays.asList("High", "Normal", "Low").contains(priority)) priority = "Normal";
        %>
        <script src="${pageContext.request.contextPath}/share/javascript/tickler-validation.js"></script>
        <script src="${pageContext.request.contextPath}/share/javascript/tickler-calendar.js"></script>
        <script>
        // i18n messages for JavaScript — encoded via SafeEncode.forJavaScript() to prevent XSS and broken JS strings
        const i18nDraftSearchUnavailable = '<carlos:encode value='<%= oscarBundle.getString("tickler.draft.searchUnavailable") %>' context="javaScriptBlock"/>';
        const i18nQuickPickFrom = '<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.quickPickFrom") %>' context="javaScriptBlock"/>';
        const i18nQuickPickReset = '<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.quickPickReset") %>' context="javaScriptBlock"/>';
        const i18nQuickPickTooltip = '<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.quickPickBtnTooltip") %>' context="javaScriptBlock"/>';
        const i18nSelectPreference = '<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.selectPreference") %>' context="javaScriptBlock"/>';

        function pasteMessageText() {
            let selectedIdx = document.serviceform.suggestedText.selectedIndex;
            document.getElementById("ticklerMessage").value = document.serviceform.suggestedText.options[selectedIdx].text;
        }

        function addQuickPick() {

            const dateInput = document.querySelector('input[name="xml_appointment_date"]');
            const container = document.getElementById('quickPickDateOptions');
            if (!dateInput || !container) return;

            container.innerHTML = ''; // Clear existing buttons

            const optionsByRow = [
                // Years row
                [
                    { label: '1y', years: 1 },
                    { label: '2y', years: 2 },
                    { label: '3y', years: 3 },
                    { label: '5y', years: 5 },
                    { label: '10y', years: 10 },
                ],
                // Months row
                [
                    { label: '1m', months: 1 },
                    { label: '2m', months: 2 },
                    { label: '3m', months: 3 },
                    { label: '6m', months: 6 },
                ],
                // Weeks and Days row
                [
                    { label: '1w', weeks: 1 },
                    { label: '2w', weeks: 2 },
                    { label: '3w', weeks: 3 },
                    { label: '1d', days: 1 },
                    { label: '2d', days: 2 },
                    { label: '3d', days: 3 },
                    { label: 'Clear', isClear: true },
                ],
            ];

            let baseDate = null;
            // Accumulate all added offsets here, by type
            let totalYears = 0;
            let totalMonths = 0;
            let totalWeeks = 0;
            let totalDays = 0;

            const display = document.createElement('div');
            display.style.margin = '5px 0';
            display.style.fontSize = '0.9em';
            display.style.color = '#337ab7';
            display.innerHTML = '&nbsp;'; // Reserve vertical space
            display.style.minHeight = '1.5em'; // Adjust height to match expected line height
            container.parentNode.insertBefore(display, container);

            // Parse a YYYY-MM-DD string as local midnight (not UTC midnight)
            function parseLocalDate(str) {
                const parts = str.split('-').map(Number);
                return new Date(parts[0], parts[1] - 1, parts[2]);
            }

            // Format a Date as YYYY-MM-DD using local date components (not UTC)
            function formatLocalDate(date) {
                const y = date.getFullYear();
                const m = String(date.getMonth() + 1).padStart(2, '0');
                const d = String(date.getDate()).padStart(2, '0');
                return y + '-' + m + '-' + d;
            }

            function parseDateInput() {
                const val = dateInput.value;
                if (!val) return new Date();
                const d = parseLocalDate(val);
                return isNaN(d) ? new Date() : d;
            }
            baseDate = parseDateInput();

            // Reset base date if user manually edits the date field,
            // so subsequent quick-pick clicks apply offsets from the new value.
            dateInput.addEventListener('change', () => {
                baseDate = parseDateInput();
                resetTotals();
                display.innerHTML = '&nbsp;';
            });

            function updateDisplayAndDate() {
                if (!baseDate) return;

                // Calculate total days from weeks + days
                const daysFromWeeks = totalWeeks * 7;
                // Combine year/month offsets, then clamp to the destination month's last day.
                const date = CarlosTicklerCalendar.offset(baseDate, totalYears * 12 + totalMonths, 0);
                // Add weeks and days
                date.setDate(date.getDate() + daysFromWeeks + totalDays);

                dateInput.value = formatLocalDate(date);

                // Build display string for total offset
                const parts = [];
                if (totalYears) parts.push(totalYears + 'y');
                if (totalMonths) parts.push(totalMonths + 'm');
                if (totalWeeks) parts.push(totalWeeks + 'w');
                if (totalDays) parts.push(totalDays + 'd');
                if (parts.length === 0) parts.push('0d');

                display.innerHTML = i18nQuickPickFrom + " " + formatLocalDate(baseDate) + ":&nbsp;&nbsp;&nbsp;&nbsp;<strong>" + parts.join(' ') + "</strong>";
            }

            function resetTotals() {
                totalYears = 0;
                totalMonths = 0;
                totalWeeks = 0;
                totalDays = 0;
            }

            optionsByRow.forEach(rowOptions => {
                const row = document.createElement('div');
                rowOptions.forEach(opt => {
                    const btn = document.createElement('button');
                    btn.textContent = opt.label;
                    btn.title = i18nQuickPickTooltip;

                    const handleOffset = (delta) => {
                        if (baseDate === null) {
                            baseDate = parseDateInput();
                            resetTotals();
                        }
                        if (opt.isClear) {
                            const now = new Date();
                            const localDate = new Date(now.getFullYear(), now.getMonth(), now.getDate());
                            baseDate = localDate;
                            resetTotals();
                            dateInput.value = formatLocalDate(localDate);
                            display.innerHTML = i18nQuickPickReset + ': <strong>0d</strong>';
                            return;
                        }

                        // Add or subtract from correct total
                        const sign = delta < 0 ? -1 : 1;
                        if (opt.years) totalYears += sign * Math.abs(delta);
                        if (opt.months) totalMonths += sign * Math.abs(delta);
                        if (opt.weeks) totalWeeks += sign * Math.abs(delta);
                        if (opt.days) totalDays += sign * Math.abs(delta);

                        updateDisplayAndDate();
                    };

                    btn.addEventListener('click', e => {
                        e.preventDefault();
                        const delta = e.shiftKey ? -1 : 1;
                        // delta multiplied by the actual unit amount
                        const multiplier = opt.years || opt.months || opt.weeks || opt.days || 0;
                        handleOffset(delta * multiplier);
                    });

                    btn.addEventListener('contextmenu', e => {
                        e.preventDefault();
                        if (opt.isClear) {
                            baseDate = null;
                            resetTotals();
                            const today = new Date();
                            dateInput.value = formatLocalDate(today);
                            display.innerHTML = i18nQuickPickReset + ': <strong>0d</strong>';
                        } else {
                            // Subtract the value for this button
                            const multiplier = opt.years || opt.months || opt.weeks || opt.days || 0;
                            handleOffset(-1 * multiplier);
                        }
                    });

                    row.appendChild(btn);
                });
                container.appendChild(row);
            });
        }

        function selectprovider(s) {
            if (self.location.href.lastIndexOf("&providerview=") > 0) a = self.location.href.substring(0, self.location.href.lastIndexOf("&providerview="));
            else a = self.location.href;
            self.location.href = a + "&providerview=" + s.options[s.selectedIndex].value;
        }

        function openBrWindow(theURL, winName, features) {
            window.open(theURL, winName, features);
        }

        function initTicklerAdd() {
            // A clinician can start typing before the popup's assets finish loading.
            const active = document.activeElement;
            if (!active || active === document.body || active === document.documentElement) {
                window.focus();
                document.ADDAPPT.keyword.focus();
                document.ADDAPPT.keyword.select();
            }
            addQuickPick();
            document.serviceform.addEventListener('change', function(event) {
                if (event.target.name === 'task_assigned_to') {
                    rememberTicklerRecipient(event.target.value);
                }
            });
        }

        /** Transport deliberate recipient choices, including a clinic change that clears the choice. */
        function rememberTicklerRecipient(value) {
            document.ADDAPPT.elements.taskTo.disabled = false;
            document.ADDAPPT.elements.taskTo.value = value;
        }

        /** Copy the whole visible draft before search; refuse incomplete forms without partial updates. */
        function prepareTicklerPatientSearch(searchForm) {
            const source = document.forms.namedItem('serviceform');
            const mappings = [['ticklerMessage', 'ticklerMessage'],
                ['xml_appointment_date', 'ticklerDraftDate'], ['priority', 'ticklerDraftPriority']];
            const controls = mappings.map(function (names) {
                return [source && source.elements.namedItem(names[0]),
                    searchForm && searchForm.elements.namedItem(names[1])];
            });
            if (controls.some(function (pair) { return pair.some(function (field) { return !field || typeof field.value !== 'string'; }); })) {
                CarlosTicklerValidation.show(i18nDraftSearchUnavailable);
                return false;
            }
            controls.forEach(function (pair) { pair[1].value = pair[0].value; });
            return true;
        }

        function initResize() {
            window.addEventListener("resize", resizeTextMessage);
            resizeTextMessage();
        }

        /****
         * This function resizes the messageBox so that the overall browser window is filled.
         ****/
        function resizeTextMessage() {
            const messageBox = document.getElementById("ticklerMessage");
            //this formula checks for empty space at the bottom, less the 20 px that corresponds to the margin-bottom
            const newHeight = messageBox.offsetHeight + window.innerHeight - document.body.clientHeight - 20;
            //only resize if the new height will be greater than 50 pixels, the original default height.
            if (newHeight > 50) messageBox.style.height = newHeight + "px";
        }

        function enableSubmitButtons() {
            var btns = document.querySelectorAll('.action-bar-bottom .btn-primary, .action-bar-bottom .btn-secondary');
            btns.forEach(function(b) { b.disabled = false; });
        }

        function validate(form, writeToEncounter) {
            writeToEncounter = writeToEncounter || false;
            CarlosTicklerValidation.reset();
            if (validateDemoNo()) {
                // Disable submit buttons to prevent double-submit
                var btns = document.querySelectorAll('.action-bar-bottom .btn-primary, .action-bar-bottom .btn-secondary');
                btns.forEach(function(b) { b.disabled = true; });

                // Create iframe once; reassign onload every call to capture current writeToEncounter
                var submitTimeout;
                var iframe = document.getElementById('ticklerSubmitFrame');
                if (!iframe) {
                    iframe = document.createElement('iframe');
                    iframe.id = 'ticklerSubmitFrame';
                    iframe.name = 'ticklerSubmitFrame';
                    iframe.style.display = 'none';
                    document.body.appendChild(iframe);
                    // NOTE: onerror fires only for network-level failures (DNS, connection refused).
                    // HTTP 4xx/5xx responses trigger onload instead — error detection is handled there.
                    iframe.onerror = function() {
                        console.error('[ticklerAdd] iframe network error during form submission');
                        alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorNetworkFailed") %>' context="javaScriptBlock"/>');
                        enableSubmitButtons();
                    };
                }

                // Reassign onload on every call so writeToEncounter is always current
                iframe.onload = function() {
                    clearTimeout(submitTimeout);
                    // Skip the initial about:blank load before the form posts
                    try {
                        if (iframe.contentWindow.location.href === 'about:blank') return;
                    } catch (e) {
                        // SecurityError: cross-origin redirect — almost certainly a session timeout
                        console.error('[ticklerAdd] iframe cross-origin access blocked — possible session expiry:', e);
                        alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSessionExpired") %>' context="javaScriptBlock"/>');
                        enableSubmitButtons();
                        return;
                    }
                    // Verify server confirmed save before proceeding
                    try {
                        if (iframe.contentDocument && iframe.contentDocument.getElementById('tickler-recipient-refused')) {
                            CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.recipient.required") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        var saveOk = iframe.contentDocument && iframe.contentDocument.getElementById('tickler-save-ok');
                        if (!saveOk) {
                            console.error('[ticklerAdd] Server did not confirm tickler save — possible server-side error');
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSaveFailed") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        if (iframe.contentDocument.getElementById('tickler-save-ok-link-failed')) {
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.warnLinkFailed") %>' context="javaScriptBlock"/>');
                        }
                        // Warn if the encounter note write failed (tickler itself was saved OK)
                        if (iframe.contentDocument.getElementById('tickler-write-encounter-failed')) {
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.warnEncounterWriteFailed") %>' context="javaScriptBlock"/>');
                        }
                    } catch (e) {
                        console.error('[ticklerAdd] Cannot read iframe response body — possible session expiry:', e);
                        alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSessionExpired") %>' context="javaScriptBlock"/>');
                        enableSubmitButtons();
                        return;
                    }
                    if (writeToEncounter) {
                        // Write to encounter: navigate the opener window with updateParent flag
                        try {
                            if (window.opener && !window.opener.closed) {
                                var ref = window.opener.location.href;
                                if (ref.indexOf("updateParent") === -1) {
                                    ref = ref + (ref.indexOf("?") > -1 ? "&" : "?") + "updateParent=true";
                                }
                                window.opener.location = ref;
                            }
                        } catch (e) {
                            console.error('[ticklerAdd] Failed to reload opener for write-to-encounter:', e);
                        }
                    } else {
                        // Regular save: partial reload via reloadNav
                        try {
                            if (window.opener && !window.opener.closed &&
                                typeof window.opener.reloadNav === 'function') {
                                window.opener.reloadNav('tickler');
                            }
                        } catch (e) {
                            console.error('[ticklerAdd] Failed to call opener.reloadNav:', e);
                        }
                    }
                    // Always broadcast for cross-window listeners (e.g. ticklerMain.jsp)
                    try {
                        var demoNo = '<carlos:encode value='<%= requestDemographicNo != null ? requestDemographicNo : "0" %>' context="javaScriptBlock"/>';<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                        // Patient-scoped listeners (encounter, patient task list) and the provider-wide list ("all").
                        ['all', demoNo].forEach(function (scope) {
                            var bc = new BroadcastChannel('carlos_tickler_refresh_' + scope);
                            bc.postMessage({ action: 'refresh' });
                            bc.close();
                        });
                    } catch (e) {
                        console.error('[ticklerAdd] BroadcastChannel broadcast failed:', e);
                        // Fallback: reload the opener directly so the tickler list stays current
                        try {
                            if (window.opener && !window.opener.closed) {
                                window.opener.location.reload();
                            }
                        } catch (fallbackErr) {
                            console.warn('[ticklerAdd] Could not reload opener — user may need to refresh manually:', fallbackErr);
                        }
                    }
                    setTimeout(function() { window.close(); }, 500);
                };

                // Set form action based on mode
                if (writeToEncounter) {
                    form.action = "<%= request.getContextPath() %>/tickler/DbTicklerAdd?writeToEncounter=true";
                } else {
                    form.action = "<%= request.getContextPath() %>/tickler/DbTicklerAdd";
                }
                form.target = 'ticklerSubmitFrame';
                form.submit();
                submitTimeout = setTimeout(function() {
                    console.error('[ticklerAdd] Form submission timed out after 30s');
                    alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSaveFailed") %>' context="javaScriptBlock"/>');
                    enableSubmitButtons();
                }, 30000);
            }
        }

        function IsDate(value) {
            let dateWrapper = new Date(value);
            return !isNaN(dateWrapper.getDate());
        }

        function validateDemoNo() {
            var valid = true;
            if (document.serviceform.demographic_no.value === "") {
                CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.msgInvalidDemographic") %>' context="javaScriptBlock"/>');
                valid = false;
            }
            if (document.serviceform.xml_appointment_date.value === "" || !IsDate(document.serviceform.xml_appointment_date.value)) {
                CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.msgMissingDate") %>' context="javaScriptBlock"/>');
                valid = false;
            }
            if (!document.serviceform.task_assigned_to ||
                    document.serviceform.task_assigned_to.options.length === 0 ||
                    document.serviceform.task_assigned_to.value === "") {
                CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.msgMustAssignProvider") %>' context="javaScriptBlock"/>');
                valid = false;
            }
            return valid;
        }

        function refresh() {
            var u = self.location.href;
            if (u.lastIndexOf("view=1") > 0) {
                self.location.href = u.substring(0, u.lastIndexOf("view=1")) + "view=0" + u.substring(u.lastIndexOf("view=1") + 6);
            } else {
                history.go(0);
            }
        }
        </script>

        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <%-- jQuery UI JS is page-specific (global-head ships only its CSS); the attachment picker is a UI dialog. --%>
        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <style>
            /* Links — CARLOS primary blue */
            a { color: var(--carlos-primary); }
            a:hover { color: #28619a; }

            /* Tickler attachments (#3984): the picker dialog styles itself; these cover the
               Manage Attachments row and the jQuery UI close control it repurposes. */
            .attachments-cell { white-space: nowrap; }
            #attachmentNames { white-space: normal; margin-top: 6px; font-size: 12px; }
            #attachmentNames .attachment-group-heading { font-weight: 600; margin-top: 4px; }
            #attachmentNames ul { list-style: none; margin: 2px 0 4px; padding-left: 1.2em; }
            #attachmentNames li { padding: 1px 0; }
            .ui-dialog { font-size: small !important; z-index: 1060; }
            .ui-widget-overlay { z-index: 1055; }
            .save-and-close-button {
                width: auto !important;
                height: auto !important;
                background-color: var(--carlos-primary) !important;
                color: #fff !important;
                border: none !important;
                border-radius: 4px !important;
                padding: 0.35rem 0.75rem !important;
                font-size: 0.8rem !important;
                white-space: nowrap;
            }
            .save-and-close-button:hover { opacity: 0.85 !important; }

            .tickler-label {
                color: var(--carlos-primary);
                font-weight: 600;
                font-size: 13px;
                white-space: nowrap;
            }

            /* Quick-pick date grid — CARLOS tokens */
            #quickPickDateOptions {
                display: block !important;
                margin-top: 6px;
            }
            #quickPickDateOptions > div {
                display: flex;
                gap: 4px;
                margin-bottom: 4px;
            }
            #quickPickDateOptions button {
                background-color: var(--carlos-bg-light);
                border: 1px solid var(--carlos-border);
                color: var(--carlos-text);
                font-size: 11px;
                padding: 3px 6px;
                cursor: pointer;
                border-radius: 3px;
                text-decoration: none;
            }
            #quickPickDateOptions button:hover {
                background-color: var(--carlos-primary);
                color: #fff;
            }

            /* Action bar */
            .action-bar-bottom {
                background: var(--carlos-bg-light);
                border-top: 1px solid var(--carlos-border);
                padding: 10px 15px;
                margin-top: 10px;
                display: flex;
                align-items: center;
                gap: 8px;
            }
        </style>
    </head>

    <body onload="initTicklerAdd();initResize()">
    <div class="container" style="max-width: 860px;">
        <div class="page-header-bar">
            <h2 class="page-header-title"><fmt:message key="tickler.ticklerAdd.titleHeading"/></h2>
        </div>
        <%
            String searchMode = request.getParameter("search_mode");
            if (searchMode == null || searchMode.isEmpty()) {
                searchMode = CarlosProperties.getInstance().getProperty("default_search_mode", "search_name");
            }
            ChartNo = bFirstDisp ? "" : request.getParameter("chart_no") == null ? "" : request.getParameter("chart_no");
        %>
        <form name="ADDAPPT" onsubmit="return prepareTicklerPatientSearch(this);" method="post" action="<%= request.getContextPath() %>/demographic/DemographicSearch">
            <input type="hidden" name="ticklerMessage" value="<carlos:encode value='<%= suggestedMessage %>' context="htmlAttribute"/>">
            <input type="hidden" name="ticklerOriginalPatient" value="<carlos:encode value='<%= requestDemographicNo %>' context="htmlAttribute"/>">
            <input type="hidden" name="ticklerDraftDate" value="">
            <input type="hidden" name="ticklerDraftPriority" value="">
            <input type="hidden" name="taskTo" ${param.taskTo eq null ? 'disabled' : ''} value="${carlos:forHtmlAttribute(param.taskTo)}">
            <input type="hidden" name="orderby" value="last_name">
            <input type="hidden" name="search_mode" value="<carlos:encode value='<%= searchMode %>' context="htmlAttribute"/>">
            <input type="hidden" name="originalpage" value="<carlos:encode value='<%= request.getContextPath() + "/tickler/ViewAddTickler" %>' context="htmlAttribute"/>">
            <input type="hidden" name="limit1" value="0">
            <input type="hidden" name="limit2" value="5">
            <input type="hidden" name="displaymode" value="Search ">
            <input type="hidden" name="appointment_date" value="2002-10-01">
            <input type="hidden" name="status" value="t">
            <input type="hidden" name="start_time" value="10:45">
            <input type="hidden" name="type" value="">
            <input type="hidden" name="duration" value="15">
            <input type="hidden" name="end_time" value="10:59">
            <input type="hidden" name="demographic_no" readonly value="">
            <input type="hidden" name="location" tabindex="4" value="">
            <input type="hidden" name="resources" tabindex="5" value="">
            <input type="hidden" name="user_id" readonly value="oscardoc, doctor">
            <input type="hidden" name="dboperation" value="search_demorecord">
            <input type="hidden" name="createdatetime" readonly value="2002-10-1 17:53:50">
            <input type="hidden" name="provider_no" value="115">
            <input type="hidden" name="creator" value="oscardoc, doctor">
            <input type="hidden" name="remarks" value="">
            <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= parentAjaxId %>' context="htmlAttribute"/>">
            <input type="hidden" name="updateParent" value="<carlos:encode value='<%= updateParent %>' context="htmlAttribute"/>">
            <table class="table table-sm">
                <tr>
                    <td colspan="2">
                        <div id="error" class="alert alert-danger" style="display:none;" role="alert"></div>
                    </td>
                </tr>
                <% if (patientDroppedForDocument) { %>
                <tr>
                    <td colspan="2">
                        <div id="choosePatientForDocument" class="alert alert-warning" role="alert"><fmt:message key="tickler.ticklerAdd.msgChoosePatientForDocument"/></div>
                    </td>
                </tr>
                <% } %>
                <tr>
                    <td style="width: 35%;" class="tickler-label"><fmt:message key="tickler.ticklerAdd.formDemoName"/>:</td>
                    <td style="width: 65%;">

                        <div class="input-group">
                            <input type="text" class="form-control" name="keyword" placeholder="<fmt:message key='tickler.ticklerAdd.phSearchDemographic'/>"
                                   size="25" value="<carlos:encode value='<%= demoName %>' context="htmlAttribute"/>">
                            <input type="submit" name="Submit" class="btn btn-primary"
                                   value="<fmt:message key="tickler.ticklerAdd.btnSearch"/>">
                        </div>

                    </td>
                </tr>
            </table>
        </form>
        <form name="serviceform" method="post" action="<%=request.getContextPath()%>/tickler/DbTicklerAdd">
            <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= parentAjaxId %>' context="htmlAttribute"/>">
            <input type="hidden" name="updateParent" value="<carlos:encode value='<%= updateParent %>' context="htmlAttribute"/>">
            <input type="hidden" name="writeToEncounter" value="<carlos:encode value='<%= writeToEncounter.toString() %>' context="htmlAttribute"/>">
            <input type="hidden" name="user_no" value="<carlos:encode value='<%= user_no %>' context="htmlAttribute"/>">

            <table class="table table-sm">

                <tr>
                    <td style="width: 35%;" class="tickler-label"><fmt:message key="tickler.ticklerAdd.formChartNo"/>:</td>
                    <%
                        String demoNoParam = requestDemographicNo;
                        String demoNoValue = (bFirstDisp || demoNoParam == null || demoNoParam.isEmpty()) ? "" : SafeEncode.forHtmlAttribute(demoNoParam);
                    %>
                    <td style="width: 65%;"><span><input type="hidden" name="demographic_no"
                                                 value="<%=demoNoValue%>"><carlos:encode value='<%= ChartNo %>' context="html"/></span>
                    </td>
                </tr>

                <tr>
                    <td class="tickler-label"><fmt:message key="tickler.ticklerAdd.formServiceDate"/></td>
                    <td><input type="date" class="form-control" name="xml_appointment_date"
                               value="<carlos:encode value='<%= xml_appointment_date %>' context="htmlAttribute"/>">
                            <div id="quickPickDateOptions" class="grid">
                                <!-- Quick pick will be added here using JavaScript -->
                            </div>
                        </td>
                </tr>
                <tr>
                    <td class="tickler-label"><fmt:message key="tickler.ticklerMain.Priority"/>:</td>
                    <td>
                        <select name="priority" class="form-select">
                            <option value="High" <%=priority.equals("High")?"selected":""%>><fmt:message key="tickler.ticklerMain.priority.high"/></option>
                            <option value="Normal" <%=priority.equals("Normal")?"selected":""%>><fmt:message key="tickler.ticklerMain.priority.normal"/></option>
                            <option value="Low" <%=priority.equals("Low")?"selected":""%>><fmt:message key="tickler.ticklerMain.priority.low"/></option>
                        </select>
                    </td>
                </tr>

                <tr>
                    <td class="tickler-label"><span id="ticklerAssignedToLabel"><fmt:message key="tickler.ticklerAdd.assignTaskTo"/></span>:</td>
                    <td>
                        <% if (unavailableTaskAssignee) { %>
                        <div class="alert alert-warning" role="alert"><fmt:message key="tickler.ticklerAdd.msgMustAssignProvider"/></div>
                        <% } %>
                        <% if (io.github.carlos_emr.carlos.commn.IsPropertiesOn.isMultisitesEnable()) { // multisite start ==========================================
                            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                            List<Site> sites = siteDao.getActiveSitesByProviderNo(user_no);
                            // The clinic list starts on "select clinic". The page used to look up the
                            // site of the login's last-opened appointment as if to preselect it, but
                            // never applied it, so that session read (another patient's visit after a
                            // second chart was opened, issue #4673) is gone and nothing is preselected.
                        %>
                        <script>
                            var _providers = [];

                            <%
                            String taskToName = oscarBundle.getString("tickler.ticklerAdd.msgMustAssignProvider");
                            boolean taskToIsMRP = false;

                            if(defaultTaskAssignee.equals("mrp") && demographic == null) {
                                taskToName = "Preference set to MRP, attach a patient.";
                                taskToIsMRP = true;
                            }
                            if(!taskTo.isEmpty()) {
                                taskToName = providerDao.getProviderNameLastFirst(taskTo);
                                taskToIsMRP = false;
                            }
                            Site site = null;
                            for (int i=0; i<sites.size(); i++) {
                                Set<Provider> siteProviders = sites.get(i).getProviders();
                                List<Provider>  siteProvidersList = new ArrayList<Provider> (siteProviders);
                                 Collections.sort(siteProvidersList,(new Provider()).ComparatorName());%>
                            _providers["<carlos:encode value='<%= sites.get(i).getName() %>' context="javaScriptBlock"/>"] = "<% Iterator<Provider> iter = siteProvidersList.iterator();
	while (iter.hasNext()) {
		Provider p=iter.next();
		if ("1".equals(p.getStatus())) {
	%><c:set var="__enc_1"><carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/></c:set><c:set var="__enc_2"><carlos:encode value='<%= p.getLastName() %>' context="html"/></c:set><c:set var="__enc_3"><carlos:encode value='<%= p.getFirstName() %>' context="html"/></c:set><option value='<carlos:encode value='${__enc_1}' context="javaScriptBlock"/>'><carlos:encode value='${__enc_2}' context="javaScript"/>, <carlos:encode value='${__enc_3}' context="javaScript"/></option><% }} %>";
                            <%
                                } %>

                            function changeSite(sel, userInitiated) {
                                sel.form.task_assigned_to.innerHTML = '<option value=""></option>' + (sel.value == "none" ? "" : _providers[sel.value]);
                                sel.style.backgroundColor = sel.options[sel.selectedIndex].style.backgroundColor;
                                // Initial rendering must leave an automatic MRP untransported.
                                if (userInitiated) rememberTicklerRecipient(sel.form.task_assigned_to.value);
                            }
                        </script>

                        <div id="selectWrapper">
                            <label for="site" class="visually-hidden"><fmt:message key="tickler.ticklerAdd.selectClinic"/></label>
                            <select id="site" class="form-select" name="site" onchange="changeSite(this, true)">
                                <option value="none" style="background-color: white"><fmt:message key="tickler.ticklerAdd.selectClinic"/></option>
                                <%
                                    for (int i = 0; i < sites.size(); i++) {
                                %>
                                <option value="<carlos:encode value='<%= sites.get(i).getName() %>' context="htmlAttribute"/>"
                                        style="background-color:'<carlos:encode value='<%= sites.get(i).getBgColor() %>' context="cssString"/>'"><carlos:encode value='<%= sites.get(i).getName() %>' context="html"/>
                                </option>
                                <% } %>
                            </select>

                            <select name="task_assigned_to" id="task_assigned_to" aria-labelledby="ticklerAssignedToLabel" class="form-select"></select>

                            <h4 id="preferenceLink" style="display:none"><small><a href="#" onclick="toggleWrappers()"><fmt:message key="tickler.ticklerAdd.linkPreference"/></a></small>
                            </h4>
                        </div>

                        <div id="nameWrapper" style="display:none">
                            <h4><% if (taskToIsMRP) { %><fmt:message key="tickler.ticklerAdd.msgPreferenceMRP"/><% } else { %><carlos:encode value='<%= taskToName %>' context="html"/><% } %> <small><a href="#" onclick="toggleWrappers()"><fmt:message key="tickler.ticklerAdd.linkChange"/></a></small></h4>
                            <input type="hidden" id="taskToBin" value="<carlos:encode value='<%= taskTo %>' context="htmlAttribute"/>">
                            <% String taskToNameBinValue = taskToIsMRP ? oscarBundle.getString("tickler.ticklerAdd.msgPreferenceMRP") : taskToName; %>
                            <input type="hidden" id="taskToNameBin" value="<carlos:encode value='<%= taskToNameBinValue %>' context="htmlAttribute"/>">
                        </div>
                        <script>
                            document.getElementById("site").value = '<%= site==null?"none":SafeEncode.forJavaScript(site.getName()) %>';
                            changeSite(document.getElementById("site"));
                        </script>

                        <% if (prop != null || (request.getParameter("taskTo") != null && !taskTo.isEmpty())) {%>
                        <script>
                            // A deliberate transported recipient also restores when Preferences is Default.
                            // Only saved preferences use the collapsed name/Preference controls.
                            <% if (prop != null) { %>
                            document.getElementById("selectWrapper").style.display = "none";
                            document.getElementById("nameWrapper").style.display = "block";
                            document.getElementById("preferenceLink").style.display = "inline-block";
                            <% } %>

                            var taskToValue = document.getElementById("taskToBin").value;
                            var taskToName = document.getElementById('taskToNameBin').value;

                            function toggleWrappers() {
                                if (document.getElementById("selectWrapper").style.display == "none") {
                                    document.getElementById("selectWrapper").style.display = "block";
                                    document.getElementById("nameWrapper").style.display = "none";
                                } else {
                                    document.getElementById("selectWrapper").style.display = "none";
                                    document.getElementById("nameWrapper").style.display = "block";
                                }
                            }

                            const prefOption = document.createElement('option');
                            prefOption.value = taskToValue;
                            prefOption.textContent = taskToName;
                            prefOption.setAttribute('selected', 'selected');
                            _providers.push(prefOption.outerHTML);

                            var newItemKey = _providers.length - 1;

                            var selSite = document.getElementById('site');
                            var optSite = document.createElement('option');
                            optSite.appendChild(document.createTextNode(i18nSelectPreference));
                            optSite.value = newItemKey;
                            optSite.setAttribute('selected', 'selected');
                            selSite.appendChild(optSite);
                            changeSite(selSite);
                        </script>
                        <%}%>

                        <% // multisite end ==========================================
                        } else {
                        %>

                        <select name="task_assigned_to" id="singleSiteTaskAssignedTo" aria-labelledby="ticklerAssignedToLabel" class="form-select" required>
                            <option value="" <%=taskTo.isEmpty() ? "selected" : ""%>><fmt:message key="tickler.recipient.required"/></option>
                            <% String proFirst = "";
                                String proLast = "";
                                String proOHIP = "";

                                for (Provider p : activeTaskProviders) {

                                    proFirst = p.getFirstName();
                                    proLast = p.getLastName();
                                    proOHIP = p.getProviderNo();

                            %>
                            <option value="<carlos:encode value='<%= proOHIP %>' context="htmlAttribute"/>" <%=taskTo.equals(proOHIP) ? "selected" : ""%>><carlos:encode value='<%= proLast %>' context="html"/>
                                , <carlos:encode value='<%= proFirst %>' context="html"/>
                            </option>
                            <%
                                }
                            %>
                        </select>
                        <% } %>

                        <% if (taskTo.isEmpty()) { %><div role="alert"><fmt:message key="tickler.recipient.required"/></div><% } %>
                        <input type="hidden" name="docType" value="<carlos:encode value='<%= request.getParameter("docType") != null ? request.getParameter("docType") : "" %>' context="htmlAttribute"/>"><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                        <input type="hidden" name="docId" value="<carlos:encode value='<%= request.getParameter("docId") != null ? request.getParameter("docId") : "" %>' context="htmlAttribute"/>"><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                    </td>
                </tr>
                <tr>
                    <td class="tickler-label"><a href="#" onclick="openBrWindow('<%= request.getContextPath() %>/tickler/ViewTicklerSuggestedText','','width=680,height=400')" style="font-weight:bold"><fmt:message key="tickler.ticklerEdit.suggestedText"/></a>:</td>
                    <td>
                        <select name="suggestedText" class="form-select" onchange="pasteMessageText()">
                            <option value="">---</option>
                            <%
                                TicklerTextSuggestDao ticklerTextSuggestDao = SpringUtils.getBean(TicklerTextSuggestDao.class);
                                for (TicklerTextSuggest tTextSuggest : ticklerTextSuggestDao.getActiveTicklerTextSuggests()) {
                            %>
                            <option><carlos:encode value='<%= tTextSuggest.getSuggestedText() %>' context="html"/></option>
                            <% } %>
                        </select>
                    </td>
                </tr>

                <tr>
                    <td class="tickler-label"><fmt:message key="tickler.attachments.label"/>:</td>
                    <td>
                        <%
                            // A new tickler has no stored attachments; the patient is whatever the
                            // form's demographic_no input holds when the picker is opened.
                            java.util.List<TicklerAttachmentData> ticklerAttachments = new java.util.ArrayList<>();
                            String ticklerAttachmentDemographicNo = null;
                        %>
                        <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsPanel.jspf" %>
                    </td>
                </tr>
                <tr>
                    <td class="tickler-label"><label for="ticklerMessage"><fmt:message key="tickler.ticklerAdd.formReminder"/>:</label></td>
                    <td><textarea name="ticklerMessage" id="ticklerMessage" class="form-control"><carlos:encode value='<%= suggestedMessage %>' context="html"/></textarea>
                    </td>
                </tr>

            </table>
            <div class="action-bar-bottom">
                <input type="button" name="Button" class="btn btn-primary"
                       value="<fmt:message key="tickler.ticklerAdd.btnSubmit"/>"
                       onclick="validate(this.form);">
                <%
                    SecurityInfoManager addSecMgr = SpringUtils.getBean(SecurityInfoManager.class);
                    boolean canWriteToEncounter = loggedInInfo != null
                            && addSecMgr.hasPrivilege(loggedInInfo, "_eChart", SecurityInfoManager.WRITE, requestDemographicNo)
                            && addSecMgr.hasPrivilege(loggedInInfo, "_casemgmt.notes", SecurityInfoManager.WRITE, requestDemographicNo);
                    if (canWriteToEncounter && requestDemographicNo != null) {
                        canWriteToEncounter = addSecMgr.isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(requestDemographicNo));
                    }
                    if (canWriteToEncounter) {
                %>
                <input type="button" name="Button" class="btn btn-secondary"
                       value="<fmt:message key="tickler.ticklerAdd.btnWriteSubmit"/>"
                       onclick="validate(this.form, true)">
                <% } %>
                <input type="button" name="Button" class="btn btn-secondary"
                       value="<fmt:message key="global.btnBack"/>"
                       onclick="window.close()">
            </div>
        </form>
        <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsDialog.jspf" %>
    </div>
    </body>
</html>
