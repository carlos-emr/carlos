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
    Modifications by CARLOS Contributors, 2026.

--%>
<%--
    ticklerEdit.jsp - Edit an existing tickler reminder

    Purpose:
    Provides a form for editing an existing tickler reminder, including updating
    the message, status, priority, assigned provider, and service date, with a
    full comment history display.

    Features:
    - Compact demographic card with patient contact details
    - Full tickler comment history display
    - Suggested text templates for common tickler messages
    - Quick-pick date selector (years, months, weeks, days offset)
    - Form submission via hidden iframe ('ticklerEditFrame') to allow post-submit
      window manipulation. The iframe.onload callback drives the opener refresh
      and window close. On success, broadcasts to BroadcastChannel(
      'carlos_tickler_refresh_<demographicNo>') so ticklerMain.jsp and
      newEncounterLayout.jsp for the same patient can reload without a full
      page refresh. The channel name is scoped per patient to prevent
      cross-patient refresh triggers. It also posts to 'carlos_tickler_refresh_all'
      (a payload-free refresh signal) because the provider-wide task list spans
      every patient and listens only there (#4993).

    Parameters:
    - tickler_no:           ID of the tickler to edit (required)
    - parentAjaxId:         Encounter navbar element ID for reload notification
    - docNo/labNo/eFormNo/hrmNo/formNo + attachmentsSubmitted (POST only):
                            Picker selections (ticklerAttachmentsPanel.jspf), see #3984
    - rendered<Type> + attachmentsRendered (POST only):
                            The stored attachments this page rendered; only these can be detached

    @since CARLOS EMR 2026
--%>
<%@page import="java.util.Set" %>
<%@page import="java.util.List" %>
<%@page import="java.util.GregorianCalendar" %>
<%@page import="java.util.Calendar" %>
<%@page import="java.util.Locale" %>
<%@page import="java.text.DateFormat" %>
<%@page import="java.text.SimpleDateFormat" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Tickler" %>
<%@page import="io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditVersion" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.TicklerComment" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.managers.TicklerManager" %>
<%@page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService" %>
<%@ page import="io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditVersion" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData" %>
<%
    TicklerManager ticklerManager = SpringUtils.getBean(TicklerManager.class);
    DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    TicklerAttachmentService ticklerAttachmentService = SpringUtils.getBean(TicklerAttachmentService.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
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
    String ticklerNoStr = request.getParameter("tickler_no");

    Integer ticklerNo = null;
    try {
        ticklerNo = Integer.valueOf(ticklerNoStr);
    } catch (NumberFormatException ignored) {
    }

    Tickler t = null;
    Demographic d = null;
    if (ticklerNo != null) {
        t = ticklerManager.getTickler(loggedInInfo, ticklerNo);
        if (t == null) {
            response.sendRedirect(request.getContextPath() + "/errorpage");
            return;
        }
        d = demographicManager.getDemographicWithExt(loggedInInfo, t.getDemographicNo());
    } else {
        response.sendRedirect(request.getContextPath() + "/errorpage");
        return;
    }

    java.util.Locale vLocale = request.getLocale();

    String selected = "";
    String stActive = LocaleUtils.getMessage(request.getLocale(), "tickler.ticklerMain.stActive");
    String stComplete = LocaleUtils.getMessage(request.getLocale(), "tickler.ticklerMain.stComplete");
    String stDeleted = LocaleUtils.getMessage(request.getLocale(), "tickler.ticklerMain.stDeleted");

    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);

    Locale locale = request.getLocale();
    DateFormat datetimeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale);
    DateFormat dateOnlyFormat = new SimpleDateFormat("yyyy-MM-dd", locale);
    DateFormat timeOnlyFormat = new SimpleDateFormat("HH:mm:ss", locale);
%>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="tickler.ticklerEdit.title"/></title>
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

            /* Section headers — CARLOS primary */
            .section-header {
                background-color: var(--carlos-primary);
                color: #fff;
                font-weight: 600;
                padding: 6px 10px;
                margin-top: 10px;
                margin-bottom: 0;
                font-size: 14px;
                border-radius: 3px 3px 0 0;
            }

            /* Demographic card */
            .demo-card {
                background: #fff;
                border: 1px solid var(--carlos-border);
                border-radius: 4px;
                padding: 10px 14px;
                margin-bottom: 10px;
                font-size: 13px;
                line-height: 1.5;
            }
            .demo-card .demo-label {
                font-weight: 600;
                color: #666;
                font-size: 11px;
                text-transform: uppercase;
                margin-bottom: 1px;
            }
            .demo-card .demo-value { font-size: 13px; }
            .demo-card .demo-name { font-size: 15px; font-weight: 600; }

            /* Message history */
            .msg-table { font-size: 13px; }
            .msg-table td { vertical-align: top; }
            .msg-table .msg-original { font-weight: 600; }
            .msg-table tr.tickler-comment-row:nth-child(odd) td { background-color: #fafafa; }
            .msg-table tr.tickler-comment-row:nth-child(even) td { background-color: #fff; }

            /* Right-side controls — compact spacing */
            .edit-controls label { font-weight: 600; font-size: 13px; margin-bottom: 2px; display: block; }
            .edit-controls .form-select, .edit-controls .form-control { margin-bottom: 10px; }

            /* Quick-pick date grid */
            .grid {
                display: grid;
                grid-template-columns: repeat(10, 1fr);
                grid-gap: 2px;
                width: 270px;
            }

            .grid a, .today-button {
                background-color: var(--carlos-bg-light);
                border: 1px solid var(--carlos-border);
                text-align: center;
                padding: 2px;
                margin: 1px;
                display: flex;
                justify-content: center;
                text-decoration: none;
                color: var(--carlos-text);
                font-size: 11px;
                border-radius: 3px;
            }

            .grid a:hover, .today-button:hover {
                background-color: var(--carlos-primary);
                color: #fff;
            }

            .today-button {
                width: 125px;
                cursor: pointer;
            }

            /* Action bar */
            .action-bar-bottom {
                background: var(--carlos-bg-light);
                border-top: 1px solid var(--carlos-border);
                padding: 10px 15px;
                margin-top: 15px;
                display: flex;
                justify-content: flex-end;
                align-items: center;
                gap: 8px;
                border-radius: 0 0 4px 4px;
            }
        </style>
        <%
            java.util.ResourceBundle oscarBundle = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
        %>
        <script src="${pageContext.request.contextPath}/share/javascript/tickler-validation.js"></script>
        <script src="${pageContext.request.contextPath}/share/javascript/tickler-calendar.js"></script>
        <script type="application/javascript">
            //open a new popup window
            function popupPage(vheight, vwidth, varpage) {
                var page = "" + varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
                var popup = window.open(page, "attachment", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                }
            }

            function pasteMessageText() {
                var selectedIdx = document.serviceform.suggestedText.selectedIndex;
                document.serviceform.newMessage.value = document.serviceform.suggestedText.options[selectedIdx].text;
            }

            function openBrWindow(theURL, winName, features) {
                window.open(theURL, winName, features);
            }

            // Add options 1 to 10 for days, weeks, months, and years
            function addQuickPick() {
                const quickPickDiv = document.getElementById('quickPickDateOptions');
                for (let i = 0; i < 40; i++) {
                    const linkButton = document.createElement('a');
                    linkButton.href = '#';
                    linkButton.addEventListener('click', function (event) {
                        event.preventDefault();
                    });
                    switch (Math.floor(i / 10)) {
                        case 0:
                            linkButton.innerText = (i % 10) + 1 + "d";
                            linkButton.onclick = function () {
                                addTime((i % 10) + 1, "days");
                            };
                            break;//1 through 10 days
                        case 1:
                            linkButton.innerText = (i % 10) + 1 + "w";
                            linkButton.onclick = function () {
                                addTime(((i % 10) + 1) * 7, "days");
                            };
                            break;//1 through 10 weeks
                        case 2:
                            linkButton.innerText = (i % 10) + 1 + "m";
                            linkButton.onclick = function () {
                                addTime((i % 10) + 1, "months");
                            };
                            break;//1 through 10 months
                        case 3:
                            linkButton.innerText = (i % 10) + 1 + "y";
                            linkButton.onclick = function () {
                                addTime(((i % 10) + 1) * 12, "months");
                            };
                            break;//1 through 10 years
                    }
                    quickPickDiv.appendChild(linkButton);
                }
            }

            function addTime(num, type) {
                let currentDate = new Date();
                if (type === "months") {
                    currentDate = CarlosTicklerCalendar.offset(currentDate, num, 0);
                } else {
                    currentDate.setDate(currentDate.getDate() + num);
                }
                const year = currentDate.getFullYear();
                const month = String(currentDate.getMonth() + 1).padStart(2, '0');
                const day = String(currentDate.getDate()).padStart(2, '0');
                document.serviceform.xml_appointment_date.value = year + "-" + month + "-" + day;
            }

            function DateAdd(startDate, numDays, numMonths, numYears) {
                var returnDate = new Date(startDate.getTime());
                var yearsToAdd = numYears;

                var month = returnDate.getMonth() + numMonths;
                if (month > 11) {
                    yearsToAdd = Math.floor((month + 1) / 12);
                    month -= 12 * yearsToAdd;
                    yearsToAdd += numYears;
                }
                returnDate.setMonth(month);
                returnDate.setFullYear(returnDate.getFullYear() + yearsToAdd);

                returnDate.setTime(returnDate.getTime() + 60000 * 60 * 24 * numDays);

                return returnDate;
            }

            Date.prototype.addMonths = function (months) {
                var dat = new Date(this.valueOf());
                dat.setMonth(dat.getMonth() + months);
                return dat;
            }

            function enableSubmitButtons() {
                var btn = document.querySelector('.action-bar-bottom [name="updateTickler"]');
                if (btn) { btn.disabled = false; }
            }

            function validate(form) {
                CarlosTicklerValidation.reset();
                if (validateDate(form)) {
                    // Disable update button to prevent double-submit
                    var btn = document.querySelector('.action-bar-bottom [name="updateTickler"]');
                    if (btn) { btn.disabled = true; }

                    // Create iframe once; reassign onload every call
                    var submitTimeout;
                    var iframe = document.getElementById('ticklerEditFrame');
                    if (!iframe) {
                        iframe = document.createElement('iframe');
                        iframe.id = 'ticklerEditFrame';
                        iframe.name = 'ticklerEditFrame';
                        iframe.style.display = 'none';
                        document.body.appendChild(iframe);
                        // NOTE: onerror fires only for network-level failures (DNS, connection refused).
                        // HTTP 4xx/5xx responses trigger onload instead — error detection is handled there.
                        iframe.onerror = function() {
                            console.error('[ticklerEdit] iframe network error during form submission');
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorNetworkFailed") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                        };
                    }

                    // Reassign onload on every call
                    iframe.onload = function() {
                        clearTimeout(submitTimeout);
                        // Skip the initial about:blank load before the form posts
                        try {
                            if (iframe.contentWindow.location.href === 'about:blank') return;
                        } catch (e) {
                            // SecurityError: cross-origin redirect — almost certainly a session timeout
                            console.error('[ticklerEdit] iframe cross-origin access blocked — possible session expiry:', e);
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSessionExpired") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        var refused = iframe.contentDocument && iframe.contentDocument.getElementById('tickler-edit-refused');
                        if (refused) {
                            CarlosTicklerValidation.show(refused.textContent);
                            document.getElementById('tickler-edit-recovery').hidden =
                                refused.getAttribute('data-review-available') !== 'true';
                            enableSubmitButtons();
                            return;
                        }
                        if (iframe.contentDocument && iframe.contentDocument.getElementById('carlos-permission-denied')) {
                            CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.permission.denied") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        var attachmentsRefused = iframe.contentDocument &&
                            iframe.contentDocument.getElementById('tickler-edit-attachments-refused');
                        if (attachmentsRefused) {
                            CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerEdit.attachments.error") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        // Someone else changed the task after this popup was opened: the server wrote nothing
                        // (HTTP 409). Say so where it stays visible and in a dialog that cannot be missed. The
                        // Update button stays disabled: this form can no longer be saved, only reopened.
                        if (iframe.contentDocument && iframe.contentDocument.getElementById('tickler-edit-stale')) {
                            CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerEdit.stale.error") %>' context="javaScriptBlock"/>');
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerEdit.stale.error") %>' context="javaScriptBlock"/>');
                            return;
                        }
                        // Verify success by checking for sentinel element in the response
                        var saveOk = iframe.contentDocument && iframe.contentDocument.getElementById('tickler-edit-ok');
                        if (!saveOk) {
                            console.error('[ticklerEdit] Server did not return expected success response (missing #tickler-edit-ok)');
                            alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSaveFailed") %>' context="javaScriptBlock"/>');
                            enableSubmitButtons();
                            return;
                        }
                        try {
                            if (window.opener && !window.opener.closed &&
                                typeof window.opener.reloadNav === 'function') {
                                window.opener.reloadNav('tickler');
                            }
                        } catch (e) {
                            console.error('[ticklerEdit] Failed to call opener.reloadNav:', e);
                        }
                        try {
                            var demoNo = '<carlos:encode value='<%= String.valueOf(t.getDemographicNo()) %>' context="javaScriptBlock"/>';
                            // Patient-scoped listeners (encounter, patient task list) and the provider-wide list ("all").
                            ['all', demoNo].forEach(function (scope) {
                                var bc = new BroadcastChannel('carlos_tickler_refresh_' + scope);
                                bc.postMessage({ action: 'refresh' });
                                bc.close();
                            });
                        } catch (e) {
                            console.error('[ticklerEdit] BroadcastChannel broadcast failed:', e);
                            // Fallback: reload the opener directly so the tickler list stays current
                            try {
                                if (window.opener && !window.opener.closed) {
                                    window.opener.location.reload();
                                }
                            } catch (fallbackErr) {
                                console.warn('[ticklerEdit] Could not reload opener — user may need to refresh manually:', fallbackErr);
                            }
                        }
                        setTimeout(function() { window.close(); }, 500);
                    };

                    form.target = 'ticklerEditFrame';
                    form.submit();
                    submitTimeout = setTimeout(function() {
                        console.error('[ticklerEdit] Form submission timed out after 30s');
                        alert('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.errorSaveFailed") %>' context="javaScriptBlock"/>');
                        enableSubmitButtons();
                    }, 30000);
                    return true;
                }
                return false;
            }

            function IsDate(value) {
                let dateWrapper = new Date(value);
                return !isNaN(dateWrapper.getDate());
            }

            function validateDate(form) {
                if (form.xml_appointment_date.value === "" || !IsDate(form.xml_appointment_date.value)) {
                    CarlosTicklerValidation.show('<carlos:encode value='<%= oscarBundle.getString("tickler.ticklerAdd.msgMissingDate") %>' context="javaScriptBlock"/>');
                    return false;
                } else {
                    return true;
                }
            }
        </script>

    </head>

    <body onLoad="addQuickPick()">
    <div class="container" style="max-width: 860px;">
        <form name="serviceform" action="<%=request.getContextPath()%>/tickler/EditTickler" method="post">
            <input type="hidden" name="method" value="editTickler"/>
            <input type="hidden" name="ticklerNo" value="<%=ticklerNo%>"/>
            <%-- The version of the task this form was rendered from; EditTickler2Action refuses a form that
                 another user's change (a completion, a deletion, a comment) has overtaken. --%>
            <input type="hidden" name="<%= TicklerEditVersion.PARAMETER %>" value="<carlos:encode value='<%= TicklerEditVersion.of(t) %>' context="htmlAttribute"/>"/>
            <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= request.getParameter("parentAjaxId") != null ? request.getParameter("parentAjaxId") : "" %>' context="htmlAttribute"/>"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
            <div class="page-header-bar">
                <h2 class="page-header-title"><fmt:message key="tickler.ticklerEdit.title"/></h2>
            </div>
            <div id="error" class="alert alert-danger" style="display:none;" role="alert"></div>
            <div id="tickler-edit-recovery" class="alert alert-warning" hidden>
                <a id="reviewCurrentTickler" target="_blank" rel="noopener"
                   href="<%=request.getContextPath()%>/tickler/ViewTicklerEdit?tickler_no=<%=ticklerNo%>"><fmt:message key="tickler.ticklerEdit.linkReviewCurrent"/></a>
            </div>

            <%-- 1. Compact demographic card --%>
            <div class="demo-card">
                <div class="row">
                    <div class="col-sm-4">
                        <div class="demo-label"><fmt:message key="tickler.ticklerEdit.demographicName"/></div>
                        <div class="demo-name"><a href="javascript:void(0)"
                            onClick="popupPage(600,800,'<%=request.getContextPath()%>/demographic/DemographicEdit?demographic_no=<%=d.getDemographicNo()%>')"><carlos:encode value='<%= d.getLastName() %>' context="html"/>, <carlos:encode value='<%= d.getFirstName() %>' context="html"/></a></div>
                        <div class="demo-value"><carlos:encode value='<%= d.getAge() %>' context="html"/> (<carlos:encode value='<%= d.getFormattedDob() %>' context="html"/>)</div>
                    </div>
                    <div class="col-sm-4">
                        <div class="demo-label"><fmt:message key="tickler.ticklerEdit.phoneNumbers"/></div>
                        <div class="demo-value">(H) <carlos:encode value='<%= d.getPhone() %>' context="html"/></div>
                        <div class="demo-value">(W) <carlos:encode value='<%= d.getPhone2() %>' context="html"/></div>
                        <div class="demo-value">(C) <carlos:encode value='<%= d.getCellPhone() %>' context="html"/></div>
                    </div>
                    <div class="col-sm-4">
                        <div class="demo-label"><fmt:message key="tickler.ticklerEdit.chartNo"/></div>
                        <div class="demo-value"><%=d.getChartNo() != null ? SafeEncode.forHtmlContent(d.getChartNo()) : ""%></div>
                        <div class="demo-label mt-1"><fmt:message key="tickler.ticklerEdit.email"/></div>
                        <div class="demo-value"><carlos:encode value='<%= d.getEmail() %>' context="html"/></div>
                    </div>
                </div>
            </div>

            <%-- 2. Message history --%>
            <div class="section-header"><fmt:message key="tickler.ticklerEdit.messages"/></div>
            <table class="table table-sm msg-table mb-0" style="border: 1px solid var(--carlos-border); border-top: none;">
                <thead>
                    <tr>
                        <th style="width:50%"><fmt:message key="tickler.ticklerEdit.messages"/></th>
                        <th><fmt:message key="tickler.ticklerEdit.addedBy"/></th>
                        <th><fmt:message key="tickler.ticklerEdit.dateAdded"/></th>
                    </tr>
                </thead>
                <tbody>
                    <%
                        // Providers are looked up by number, never through the tickler's lazy creator and assignee
                        // references: a number with no provider row (a provider removed, or never imported) left
                        // the reference null, or an unloadable proxy, and the page failed. The number is shown then.
                        ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
                        String creatorNo = t.getCreator();
                        Provider creator = creatorNo == null || creatorNo.isBlank() ? null : providerDao.getProvider(creatorNo);
                    %>
                    <tr class="msg-original">
                        <td style="white-space:pre-wrap;"><carlos:encode value='<%= t.getMessage() %>' context="html"/></td>
                        <td><% if (creator == null) { %><carlos:encode value='<%= creatorNo %>' context="html"/><% } else { %><carlos:encode value='<%= creator.getLastName() %>' context="html"/>, <carlos:encode value='<%= creator.getFirstName() %>' context="html"/><% } %></td>
                        <td><%=datetimeFormat.format(t.getCreateDate())%></td>
                    </tr>
                    <%
                        Set<TicklerComment> tComments = t.getComments();
                        for (TicklerComment tc : tComments) {
                            // TicklerComment.provider is @NotFound(IGNORE); an orphaned legacy comment
                            // has a null provider and must not abort the page.
                            Provider commentProvider = tc.getProvider();
                    %>
                    <tr class="tickler-comment-row">
                        <td style="white-space:pre-wrap;"><carlos:encode value='<%= tc.getMessage() %>' context="html"/></td>
                        <td><% if (commentProvider != null) { %><carlos:encode value='<%= commentProvider.getLastName() %>' context="html"/>, <carlos:encode value='<%= commentProvider.getFirstName() %>' context="html"/><% } %></td>
                        <td><%=datetimeFormat.format(tc.getUpdateDate())%></td>
                    </tr>
                    <%}%>
                </tbody>
            </table>

            <%-- 3. Edit area — two-column layout --%>
            <div class="row mt-3">
                <%-- Left column: suggested text + message textarea --%>
                <div class="col-md-7">
                    <div class="section-header"><fmt:message key="tickler.ticklerEdit.newMessage"/></div>
                    <div style="border: 1px solid var(--carlos-border); border-top: none; padding: 10px;">
                        <div class="d-flex align-items-center gap-2 mb-2">
                            <label for="suggestedText" class="mb-0" style="white-space: nowrap; font-size: 13px;">
                                <a href="javascript:void(0)"
                                   onclick="openBrWindow('<%= request.getContextPath() %>/tickler/ViewTicklerSuggestedText','tickler_suggested_text','width=680,height=400')"
                                   style="font-weight:bold"><fmt:message key="tickler.ticklerEdit.suggestedText"/></a>:
                            </label>
                            <select class="form-select form-select-sm" name="suggestedText" id="suggestedText" style="flex:1;">
                                <option value="">---</option>
                                <%
                                    TicklerTextSuggestDao ticklerTextSuggestDao = (TicklerTextSuggestDao) SpringUtils.getBean(TicklerTextSuggestDao.class);
                                    for (TicklerTextSuggest tTextSuggest : ticklerTextSuggestDao.getActiveTicklerTextSuggests()) { %>
                                <option><carlos:encode value='<%= tTextSuggest.getSuggestedText() %>' context="html"/></option>
                                <% } %>
                            </select>
                            <input type="button" class="btn btn-outline-secondary btn-sm" name="pasteMessage" onclick="pasteMessageText()"
                                   value="<fmt:message key="tickler.ticklerEdit.pasteMessage"/>"/>
                        </div>
                        <textarea class="form-control" rows="10" id="newMessage" name="newMessage"></textarea>
                    </div>
                </div>

                <%-- Right column: status, priority, assigned to, service date, quick-pick --%>
                <div class="col-md-5 edit-controls">
                    <div class="section-header"><fmt:message key="tickler.ticklerEdit.status"/> / <fmt:message key="tickler.ticklerEdit.priority"/></div>
                    <div style="border: 1px solid var(--carlos-border); border-top: none; padding: 10px;">
                        <label for="status"><fmt:message key="tickler.ticklerEdit.status"/></label>
                        <select class="form-select" name="status" id="status">
                            <% if (t.getStatusDesc(vLocale).equals(stActive)){selected="selected";}else{selected="";}%>
                            <option <%=selected%> value="A"><fmt:message key="tickler.ticklerMain.stActive"/></option>
                            <% if (t.getStatusDesc(vLocale).equals(stComplete)){selected="selected";}else{selected="";}%>
                            <option <%=selected%> value="C"><fmt:message key="tickler.ticklerMain.stComplete"/></option>
                            <% if (t.getStatusDesc(vLocale).equals(stDeleted)){selected="selected";}else{selected="";}%>
                            <option <%=selected%> value="D"><fmt:message key="tickler.ticklerMain.stDeleted"/></option>
                        </select>

                        <label for="priority"><fmt:message key="tickler.ticklerEdit.priority"/></label>
                        <select class="form-select" name="priority" id="priority">
                            <% if (t.getPriority() == Tickler.PRIORITY.High) { selected = "selected"; } else { selected = ""; }%>
                            <option <%=selected%> value="High"><fmt:message key="tickler.ticklerMain.priority.high"/></option>
                            <% if (t.getPriority() == Tickler.PRIORITY.Normal) { selected = "selected"; } else { selected = ""; }%>
                            <option <%=selected%> value="Normal"><fmt:message key="tickler.ticklerMain.priority.normal"/></option>
                            <% if (t.getPriority() == Tickler.PRIORITY.Low) { selected = "selected"; } else { selected = ""; }%>
                            <option <%=selected%> value="Low"><fmt:message key="tickler.ticklerMain.priority.low"/></option>
                        </select>

                        <label for="assignedToProviders"><fmt:message key="tickler.ticklerEdit.assignedTo"/></label>
                        <select class="form-select" name="assignedToProviders" id="assignedToProviders">
                            <%
                                List<Provider> providers = providerDao.getActiveProviders();
                                String assignedNo = t.getTaskAssignedTo();
                                boolean assigneeOffered = false;
                                for (Provider p : providers) {
                                    assigneeOffered |= p.getProviderNo().equals(assignedNo);
                                }
                                if (!assigneeOffered && assignedNo != null && !assignedNo.isBlank()) {
                                    // A tickler assigned to a provider made inactive since: the list offers only
                                    // active providers, so the first one showed selected and the next save, for any
                                    // reason, reassigned the tickler to them. Keep the assignee, first and selected.
                                    Provider assignee = providerDao.getProvider(assignedNo);
                            %>
                            <option selected value="<carlos:encode value='<%= assignedNo %>' context="htmlAttribute"/>"><% if (assignee == null) { %><carlos:encode value='<%= assignedNo %>' context="html"/><% } else { %><carlos:encode value='<%= assignee.getLastName() %>' context="html"/>, <carlos:encode value='<%= assignee.getFirstName() %>' context="html"/><% if (!"1".equals(assignee.getStatus())) { %> (<fmt:message key="admin.provider.formStatusInactive"/>)<% } } %></option>
                            <%
                                }
                                for (Provider p : providers) {
                                    if (p.getProviderNo().equals(assignedNo)) { selected = "selected"; } else { selected = ""; }
                            %>
                            <option <%=selected%> value="<carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/>"><carlos:encode value='<%= p.getLastName() %>' context="html"/>, <carlos:encode value='<%= p.getFirstName() %>' context="html"/></option>
                            <% } %>
                        </select>

                        <%
                            DateFormat dateformat = new SimpleDateFormat("yyyy-MM-dd");
                            String strDate = dateformat.format(t.getServiceDate());
                        %>
                        <label for="xml_appointment_date"><fmt:message key="tickler.ticklerEdit.serviceDate"/></label>
                        <input name="xml_appointment_date" class="form-control" id="xml_appointment_date" type="date"
                               maxlength="10" value="<%=strDate%>"/>

                        <div id="todayButton" class="today-button mt-2" onclick="addTime(0, 'days')"><fmt:message key="tickler.ticklerEdit.btnToday"/></div>
                        <div id="quickPickDateOptions" class="grid"></div>
                    </div>
                </div>
            </div>

            <%-- 3b. Attachments (#3984): documents, labs, eForms, forms and HRM reports from the shared picker --%>
            <div class="section-header mt-3"><fmt:message key="tickler.attachments.label"/></div>
            <div style="border: 1px solid var(--carlos-border); border-top: none; padding: 10px;">
                <%
                    java.util.List<TicklerAttachmentData> ticklerAttachments = ticklerAttachmentService.listAttachments(loggedInInfo, t);
                    String ticklerAttachmentDemographicNo = String.valueOf(t.getDemographicNo());
                %>
                <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsPanel.jspf" %>
            </div>

            <%-- 4. Sticky action bar --%>
            <div class="action-bar-bottom">
                <oscar:oscarPropertiesCheck property="tickler_email_enabled" value="true">
                    <label class="mb-0 me-2" style="font-size:13px;">
                        <input type="checkbox" name="emailDemographic" value="true" class="form-check-input me-1"/>
                        <fmt:message key="tickler.ticklerEdit.emailDemographic"/>
                    </label>
                </oscar:oscarPropertiesCheck>
                <input type="button" class="btn btn-primary" name="updateTickler"
                       value="<fmt:message key="tickler.ticklerEdit.update"/>" onClick="validate(this.form)"/>
                <input type="button" class="btn btn-secondary" name="cancelChangeTickler"
                       value="<fmt:message key="global.btnBack"/>" onClick="window.close()"/>
            </div>
        </form>
        <%@ include file="/WEB-INF/jsp/tickler/ticklerAttachmentsDialog.jspf" %>
    </div>

    </body>
</html>
