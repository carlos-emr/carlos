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
    addappointment.jsp - Add/Create Appointment Form

    Purpose:
        Renders the appointment creation and editing form with patient selection,
        scheduling details, and appointment metadata entry.

    Features:
        - Server-side patient name resolution via demographic_no (avoids PHI in URLs)
        - Patient keyword search with demographic autocomplete
        - Appointment type templates with auto-fill support
        - Double-booking and group appointment detection
        - Multi-site location support
        - Patient status, alert, and do-not-book banners

    Parameters:
        - provider_no      : Target provider number
        - year             : Appointment year
        - month            : Appointment month (1-based)
        - day              : Appointment day
        - start_time       : Appointment start time (HHmm)
        - end_time         : Appointment end time (HHmm)
        - duration         : Appointment duration in minutes
        - demographic_no   : Patient demographic number (optional — used for prefill and server-side name lookup)
        - bFirstDisp       : "true" when opening blank form; "false" when prefilling from badge/worklist
        - appointment_no   : Existing appointment number for edit mode

    @since CARLOS 2026.03
--%>
<!DOCTYPE HTML>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_appointment" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_appointment");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@ page import="java.util.Set" %>
<%@ page import="java.util.HashSet" %>

<%@ page import="java.text.SimpleDateFormat" %>
<%@ page import="java.time.LocalDateTime" %>
<%@ page import="java.time.format.DateTimeFormatter" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page import="java.time.format.FormatStyle" %>
<%@ page import="java.time.ZoneId" %>

<%@ page import="java.util.*, java.lang.*, io.github.carlos_emr.carlos.appt.*" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr" %>
<%@ page import="io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.decisionSupport.BillingGuidelines" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.data.EctFormData" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>

<%@ page import="io.github.carlos_emr.carlos.commn.model.AppointmentStatus" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicCust" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicCustDao" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.EncounterForm" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.EncounterFormDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Facility" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProviderManager" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.ProgramManager2" %>
<%@ page import="io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence" %>

<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>

<%@ page import="io.github.carlos_emr.carlos.managers.LookupListManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.LookupList" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Site" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.AppointmentType" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ page import="io.github.carlos_emr.carlos.appt.JdbcApptImpl" %>
<%@ page import="io.github.carlos_emr.carlos.appt.ApptUtil" %>
<%@ page import="io.github.carlos_emr.carlos.appt.ApptData" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationList" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationResolver" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.commn.SiteChoice" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("appointmentLocale", io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${appointmentLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (Polish: kliknij przycisk "szukaj"),
     which ended the string, so the script failed to parse in that language. --%>
<fmt:message key="Appointment.msgFillNameField" var="fillNameFieldMessage"/>
<fmt:message key="Appointment.textTooLong" var="appointmentTextTooLong"/>
<fmt:message key="Appointment.textInvalidUnicode" var="appointmentTextInvalidUnicode"/>
<fmt:message key="Appointment.formName" var="appointmentTextName"/>
<fmt:message key="Appointment.formReason" var="appointmentTextReason"/>
<fmt:message key="Appointment.formNotes" var="appointmentTextNotes"/>
<fmt:message key="Appointment.formResources" var="appointmentTextResources"/>



<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags/appointment" prefix="appt" %>

<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>

<%

    String DONOTBOOK = "Do_Not_Book";
    String curProvider_no = request.getParameter("provider_no");
    String curDoctor_no = request.getParameter("doctor_no") != null ? request.getParameter("doctor_no") : "";
    String curUser_no = (String) session.getAttribute("user");
    String userfirstname = (String) session.getAttribute("userfirstname");
    String userlastname = (String) session.getAttribute("userlastname");

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    int everyMin = providerPreference.getEveryMin();

    boolean appointmentTextRetry = Boolean.TRUE.equals(request.getAttribute("appointmentTextRetry"))
            || request.getAttribute("appointmentValidationErrors") != null;
    boolean bFirstDisp = true; //this is the first time to display the window
    boolean bFromWL = false; //this is from waiting list page

    if (request.getParameter("bFirstDisp") != null) bFirstDisp = (request.getParameter("bFirstDisp")).equals("true");
    if (appointmentTextRetry) bFirstDisp = false;
    if (request.getParameter("demographic_no") != null) bFromWL = true;

    String duration = request.getParameter("duration") != null ? (request.getParameter("duration").equals(" ") || request.getParameter("duration").equals("") || request.getParameter("duration").equals("null") ? ("" + everyMin) : request.getParameter("duration")) : ("" + everyMin);

    //check for management fee code eligibility
    Set<String> billingRecommendations = new HashSet<String>();
    try {
        List<DSConsequence> list = BillingGuidelines.getInstance().evaluateAndGetConsequences(loggedInInfo, request.getParameter("demographic_no"), curProvider_no);

        for (DSConsequence dscon : list) {
            if (dscon.getConsequenceStrength().equals(DSConsequence.ConsequenceStrength.recommendation)) {
                String recommendation = new String(dscon.getText());
                billingRecommendations.add(recommendation);
            }
        }
    } catch (Exception e) {
        MiscUtils.getLogger().error("Error", e);
    }
%>


<%
    DemographicCustDao demographicCustDao = (DemographicCustDao) SpringUtils.getBean(DemographicCustDao.class);
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    EncounterFormDao encounterFormDao = SpringUtils.getBean(EncounterFormDao.class);
    OscarAppointmentDao appointmentDao = SpringUtils.getBean(OscarAppointmentDao.class);

    ProviderManager providerManager = SpringUtils.getBean(ProviderManager.class);
    ProgramManager programManager = SpringUtils.getBean(ProgramManager.class);

    String providerNo = loggedInInfo.getLoggedInProviderNo();
    Facility facility = loggedInInfo.getCurrentFacility();

    List<Program> programs = programManager.getActiveProgramByFacility(providerNo, facility.getId());

    LookupListManager lookupListManager = SpringUtils.getBean(LookupListManager.class);
    LookupList reasonCodes = lookupListManager.findLookupListByName(loggedInInfo, "reasonCode");
    pageContext.setAttribute("reasonCodes", reasonCodes);

    int iPageSize = 5;

    ApptData apptObj = ApptUtil.getAppointmentFromSession(request);

    CarlosProperties pros = CarlosProperties.getInstance();
    boolean statusEditable = pros.isAppointmentStatusEditingEnabled();
    Boolean isMobileOptimized = session.getAttribute("mobileOptimized") != null;

    AppointmentStatusMgr apptStatusMgr = new AppointmentStatusMgrImpl();
    List<AppointmentStatus> allStatus = apptStatusMgr.getAllActiveStatus();

    String useProgramLocation = CarlosProperties.getInstance().getProperty("useProgramLocation");
    String moduleNames = CarlosProperties.getInstance().getProperty("ModuleNames");
    boolean caisiEnabled = moduleNames != null && org.apache.commons.lang3.StringUtils.containsIgnoreCase(moduleNames, "Caisi");
    boolean locationEnabled = caisiEnabled && (useProgramLocation != null && useProgramLocation.equals("true"));

    ProgramManager2 programManager2 = SpringUtils.getBean(ProgramManager2.class);

    // The Location List replaces the free-text location only while it has an active item and no
    // site setup (multisite, scheduleSiteID, CAISI programs) is configured; those keep their controls.
    AppointmentLocationList appointmentLocations = SpringUtils.getBean(AppointmentLocationResolver.class).load();
    boolean locationMode = appointmentLocations.isLocationMode();
%>

<html>
    <head>
        <fmt:message key="appointment.type.reason.length.error" var="typeReasonLengthError"/>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/appointmentTypeReason.js"></script>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/appointmentLocationSelect.js"></script>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/dobSearchKeyword.js"></script>
        <fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <script src="${pageContext.request.contextPath}/share/javascript/codePointLengthLimits.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <script src="${pageContext.request.contextPath}/js/checkDate.js"></script>
        <script src="${pageContext.request.contextPath}/js/appointmentPatientLink.js"></script>
        <script src="${pageContext.request.contextPath}/js/appointmentTextBounds.js"></script>
        <title><fmt:message key="appointment.addappointment.title"/></title>

        <style>
.ui-selectmenu-button.ui-button {
                width: 100% !important;
            }

            .ui-button {
                padding: 10px !important;
            }

            .ui-icon {
                width: 12px !important;
                height: 12px !important;
            }

            textarea {
                width: 100%;
            }

            body, html {
                --color: #945;
                --size: 2rem;
                --border: calc(var(--size) * 0.125);
                --borderRadius: calc(var(--size) * 0.5);
                --labelSize: calc(var(--size) * 0.75);
                --margin: calc(var(--size) * 0.25);
                --marginLeft: calc(var(--size) + calc(var(--size) * 0.5));
            }

            .time {
                background-image: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><circle cx='20' cy='20' r='18.5' fill='none' stroke='%23222' stroke-width='3' /><path d='M20,4 20,8 M4,20 8,20 M36,20 32,20 M20,36 20,32' stroke='%23bbb' stroke-width='1' /><circle cx='20' cy='20' r='2' fill='%23222' stroke='%23222' stroke-width='2' /></svg>");
                background-position: var(--margin) 50%;
                background-repeat: no-repeat;
                background-size: var(--size) var(--size);
                border: var(--border);
                border-radius: var(--borderRadius);
                color: #222;
                font-size: var(--size);
                padding: var(--margin) var(--margin) var(--margin) var(--marginLeft);
                transition: backgroundImage 0.25s;
            }
        </style>
        <%
            // multisites start ==================
            SiteDao siteDao = (SiteDao) SpringUtils.getBean("siteDao");
            List<Site> sites = siteDao.getActiveSitesByProviderNo((String) session.getAttribute("user"));
            boolean bMultisites = IsPropertiesOn.isMultisitesEnable();
            // multisites end ==================
            if (bMultisites) { %>
        <style>
            <% for (Site s:sites) {
                String safeSiteClass = s.getShortName() != null ? s.getShortName().trim() : "";
                String safeSiteBg = SiteChoice.cssColor(s.getBgColor(), "");
                if (safeSiteClass.matches("[A-Za-z_][A-Za-z0-9_-]{0,63}") && !safeSiteBg.isEmpty()) { %>
            .<%= SafeEncode.forHtmlContent(safeSiteClass) %> {
                background-color: <%= SafeEncode.forHtmlContent(safeSiteBg) %>;
            }
            <% } } %>
        </style>
        <% } %>
        <style>
            <% for (int i = 0; i < allStatus.size(); i++) {
                AppointmentStatus apptStatus = allStatus.get(i);
                String safeStatusClass = apptStatus.getStatus() != null ? apptStatus.getStatus().trim() : "";
                String safeStatusColor = SiteChoice.cssColor(apptStatus.getColor(), "");
                if (safeStatusClass.matches("[A-Za-z_][A-Za-z0-9_-]{0,63}") && !safeStatusColor.isEmpty()) { %>
            .<%= SafeEncode.forHtmlContent(safeStatusClass) %> {
                background-color: <%= SafeEncode.forHtmlContent(safeStatusColor) %>;
            }
            <% } } %>
        </style>

        <script>

            function updateTime() {
                const reTime = /^([0-1][0-9]|2[0-3]):[0-5][0-9]$/;
                const time = document.ADDAPPT.start_time.value;
                if (reTime.exec(time)) {
                    const minute = Number(time.substring(3, 5));
                    const minuteDeg = Number(time.substring(3, 5)) * 360 / 60;
                    const hourDeg = (Number(time.substring(0, 2)) % 12 + (minute / 60)) * 360 / 12;
                    console.log("minute=" + minute + " minDeg =" + minuteDeg);
                    document.getElementById("header").style.backgroundImage = `url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><circle cx='20' cy='20' r='18.5' fill='none' stroke='%23222' stroke-width='3' /><path d='M20,4 20,8 M4,20 8,20 M36,20 32,20 M20,36 20,32' stroke='%23bbb' stroke-width='1' /><circle cx='20' cy='20' r='2' fill='%23222' stroke='%23222' stroke-width='2' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,4 20.5,4 21.5,24.5 Z' fill='%23222' style='transform:rotate(` + minuteDeg + `deg); transform-origin: 50% 50%;' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,8.5 20.5,8.5 21.5,24.5 Z' style='transform:rotate(` + hourDeg + `deg); transform-origin: 50% 50%;' /></svg>")`;
                }
            }

            function onAdd() {
                const form = document.ADDAPPT;
                if (form.displaymode.value !== 'Search ' && form.displaymode.value !== 'Group Appt'
                        && !CarlosAppointmentTextBounds.validate(form, showJSAlert)) return false;
                return calculateEndTime();
            }

            function setfocus() {
                this.focus();
                document.ADDAPPT.keyword.focus();
                document.ADDAPPT.keyword.select();
            }

            function moveAppt() {
                var determinator = 0;
                determinator = localStorage.getItem('copyPaste');
                if (determinator == 1) {  //This means we are moving an appt
                    // Use the server-rendered restriction argument for automatic paste too.
                    var pasteButton = document.getElementById('pasteButton');
                    if (pasteButton) pasteButton.click();
                    document.forms['ADDAPPT'].displaymode.value = 'Add Appointment';
                    //$("#pasteButton").trigger( "click" );
                    //$("#addButton").trigger( "click" );
                    localStorage.setItem('copyPaste', '0');  //reset
                }
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            function showJSAlert(msg) {
                var el = document.getElementById('jsAlertBanner');
                el.querySelector('#jsAlertText').textContent = msg;
                el.style.display = '';
            }

            function onBlockFieldFocus(obj) {
                obj.blur();
                document.ADDAPPT.keyword.focus();
                document.ADDAPPT.keyword.select();
                showJSAlert("${carlos:forJavaScript(fillNameFieldMessage)}");
            }

            function checkTypeNum(typeIn) {
                var typeInOK = true;
                var i = 0;
                var length = typeIn.length;
                var ch;

                // walk through a string and find a number
                if (length >= 1) {
                    while (i < length) {
                        ch = typeIn.substring(i, i + 1);
                        if (ch == ":") {
                            i++;
                            continue;
                        }
                        if ((ch < "0") || (ch > "9")) {
                            typeInOK = false;
                            break;
                        }
                        i++;
                    }
                } else typeInOK = false;
                return typeInOK;
            }

            function checkTimeTypeIn(obj) {
                var colonIdx;
                if (!checkTypeNum(obj.value)) {
                    showJSAlert("<fmt:message key="Appointment.msgFillTimeField"/>");
                } else {
                    colonIdx = obj.value.indexOf(':');
                    if (colonIdx == -1) {
                        if (obj.value.length < 3) showJSAlert("<fmt:message key="Appointment.msgFillValidTimeField"/>");
                        obj.value = obj.value.substring(0, obj.value.length - 2) + ":" + obj.value.substring(obj.value.length - 2);
                    }
                }

                var hours = "";
                var minutes = "";

                colonIdx = obj.value.indexOf(':');
                if (colonIdx < 1)
                    hours = "00";
                else if (colonIdx == 1)
                    hours = "0" + obj.value.substring(0, 1);
                else
                    hours = obj.value.substring(0, 2);

                minutes = obj.value.substring(colonIdx + 1, colonIdx + 3);
                if (minutes.length == 0)
                    minutes = "00";
                else if (minutes.length == 1)
                    minutes = "0" + minutes;
                else if (minutes > 59)
                    minutes = "00";

                obj.value = hours + ":" + minutes;
            }

            var readOnly = false;
            var groupBookingRestricted = false;

            function checkDateTypeIn(obj) {
                if (obj.value == '') {
                    showJSAlert("Date cannot be empty");
                    return false;
                } else {
                    obj.value = obj.value.replace(/\//g, "-");
                    if (!check_date(obj.name))
                        return false;
                }
            }

            function calculateEndTime() {
                var stime = document.ADDAPPT.start_time.value;
                var vlen = stime.indexOf(':') == -1 ? 1 : 2;
                var shour = stime.substring(0, 2);
                var smin = stime.substring(stime.length - vlen);
                var duration = document.ADDAPPT.duration.value;

                if (isNaN(duration)) {
                    showJSAlert("<fmt:message key="Appointment.msgFillTimeField"/>");
                    return false;
                }

                if (parseInt(duration, 10) == 0) {
                    duration = 1;
                }
                if (parseInt(duration, 10) < 0) {
                    duration = Math.abs(parseInt(duration, 10));
                }

                var lmin = parseInt(smin, 10) + parseInt(duration, 10) - 1;
                var lhour = parseInt(lmin / 60);

                if ((lmin) > 59) {
                    shour = parseInt(shour, 10) + lhour;
                    shour = shour < 10 ? ("0" + shour) : shour;
                    smin = lmin - 60 * lhour;
                } else {
                    smin = lmin;
                }

                smin = smin < 10 ? ("0" + smin) : smin;
                document.ADDAPPT.end_time.value = shour + ":" + smin;

                if (shour > 23) {
                    showJSAlert("<fmt:message key="Appointment.msgCheckDuration"/>");
                    return false;
                }

                //no show
                if (document.ADDAPPT.keyword.value.substring(0, 1) === "." && document.ADDAPPT.demographic_no.value === "") {
                    document.ADDAPPT.status.value = 'N';
                }

                return true;
            }

            function onNotBook() {
                document.forms[0].keyword.value = "<%=DONOTBOOK%>";
                // Assigning value fires no input/blur event, so drop the patient link
                // explicitly: Do Not Book is a deliberate non-patient booking.
                CarlosAppointmentPatientLink.unlink(document.forms[0].keyword);
            }

            function onButRepeat() {
                document.forms[0].action = "<%=request.getContextPath() %>/appointment/appointmentrepeatbooking";
                // Settle the patient link BEFORE calculateEndTime(): its "." no-show rule
                // reads #demographic_no, and submitForm() would settle only afterwards,
                // leaving a stale link to suppress status N on a hand-edited name.
                CarlosAppointmentPatientLink.settle(document.forms[0]);
                if (calculateEndTime()) {
                    CarlosAppointmentPatientLink.submitForm(document.forms[0]);
                }
            }

            <% if(apptObj!=null) { %>

            function pasteAppt(multipleSameDayGroupAppt) {
                groupBookingRestricted = !!multipleSameDayGroupAppt;

                var warnMsgId = document.getElementById("tooManySameDayGroupApptWarning");

                if (multipleSameDayGroupAppt) {
                    warnMsgId.style.display = "block";
                    ['groupButton', 'addButton', 'pasteButton', 'apptRepeatButton'].forEach(function (id) {
                        var button = document.getElementById(id);
                        if (button) button.style.display = 'none';
                    });
                } else {
                    warnMsgId.style.display = "none";
                }

                document.forms[0].duration.value = "<carlos:encode value='<%= apptObj.getDuration() %>' context="javaScriptBlock"/>";
                //document.forms[0].chart_no.value = "<carlos:encode value='<%= apptObj.getChart_no() %>' context="javaScriptBlock"/>";
                document.forms[0].keyword.value = "<carlos:encode value='<%= apptObj.getName() %>' context="javaScriptBlock"/>";
                document.forms[0].demographic_no.value = "<carlos:encode value='<%= apptObj.getDemographic_no() %>' context="javaScriptBlock"/>";
                // The pasted name and link belong together; make them the new baseline. ApptData
                // carries no alert/status/MRP, so a different patient clears the MRP and hides
                // the previous patient's banners rather than leave them describing the wrong chart.
                CarlosAppointmentPatientLink.rebase(document.forms[0].keyword);
                document.forms[0].reason.value = "<carlos:encode value='<%= apptObj.getReason() %>' context="javaScriptBlock"/>";
                document.forms[0].reasonCode.value = "<carlos:encode value='<%= apptObj.getReasonCode() %>' context="javaScriptBlock"/>";
                document.forms[0].notes.value = "<carlos:encode value='<%= apptObj.getNotes() %>' context="javaScriptBlock"/>";
                document.forms[0].resources.value = "<carlos:encode value='<%= apptObj.getResources() %>' context="javaScriptBlock"/>";
                document.forms[0].type.value = "<carlos:encode value='<%= apptObj.getType() %>' context="javaScriptBlock"/>";
                document.forms[0].type.dataset.previousReason = document.forms[0].type.selectedOptions[0]?.dataset.reason || '';
                document.forms[0].type.dataset.previousType = document.forms[0].type.value;
                <% if (locationMode) {
                    // A pasted appointment keeps its location (a cut is a move): its item when the
                    // dropdown offers it, the active item its typed text names, or otherwise its name
                    // as a legacy option (an item disabled since), which saves the name without a code.
                    AppointmentLocationList.Choice pasted = appointmentLocations.pastedChoice(apptObj.getLocationCode(), apptObj.getLocation());
                %>
                selectAppointmentLocationCode(document.forms[0].locationCode, "<carlos:encode value='<%= pasted.value() %>' context="javaScriptBlock"/>");
                <% if (pasted.legacy() != null) { %>
                <%-- Raw on purpose: the label is encoded for JavaScript below and set as option text, never parsed as HTML. --%>
                <fmt:message key="appointment.location.legacyOption" var="pastedLegacyLabel"><fmt:param value="<%= pasted.legacy().trim() %>"/></fmt:message>
                offerLegacyAppointmentLocation(document.forms[0].locationCode, document.forms[0].location,
                    "<carlos:encode value='<%= pasted.legacy() %>' context="javaScriptBlock"/>",
                    "<carlos:encode value="${pastedLegacyLabel}" context="javaScriptBlock"/>");
                <% } %>
                <% } else { %>
                document.forms[0].location.value = "<carlos:encode value='<%= apptObj.getLocation() %>' context="javaScriptBlock"/>";
                <% } %>
                if ('<carlos:encode value='<%= apptObj.getUrgency() %>' context="javaScriptBlock"/>' == 'critical') {
                    document.forms[0].urgency.checked = "checked";
                }

                <% if ("true".equals(pros.getProperty("appointment.paste.status","false"))) {
                       String pasteStatus = ApptUtil.activeClipboardStatus(apptObj.getStatus(), allStatus);
                       if (pasteStatus != null) { %>
                document.forms[0].status.value = "<carlos:encode value='<%= pasteStatus %>' context="javaScriptBlock"/>";
                <%     }
                   } %>
                <%if(!locationMode && "true".equals(pros.getProperty("appointment.paste.location","false"))) {%>
                document.forms[0].location.value = "<carlos:encode value='<%= apptObj.getLocation() %>' context="javaScriptBlock"/>";
                <%}%>


            }

            <% } %>


            function openTypePopup() {
                windowprops = "height=230,width=500,location=no,scrollbars=no,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=100,left=100";
                var popup = window.open("appointmentTypeAction?type=" + document.forms['ADDAPPT'].type.value, "Appointment Type", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function setType(typeSel, reasonSel, locSel, durSel, notesSel, resSel) {
                document.forms['ADDAPPT'].type.value = typeSel;
                document.forms['ADDAPPT'].type.dataset.previousReason = document.forms['ADDAPPT'].type.selectedOptions[0]?.dataset.reason || '';
                document.forms['ADDAPPT'].type.dataset.previousType = document.forms['ADDAPPT'].type.value;
                document.forms['ADDAPPT'].reason.value = reasonSel;
                // The blank entry, and a type kept because the list does not hold it, carry no settings:
                // choosing one leaves the duration, notes, resources and location as they are. Their
                // missing settings were written in as "undefined", and an empty duration left no end
                // time (#6921).
                if (durSel === undefined || durSel === '') {
                    return;
                }
                document.forms['ADDAPPT'].duration.value = durSel;
                document.forms['ADDAPPT'].notes.value = notesSel;
                document.forms['ADDAPPT'].resources.value = resSel;
                var loc = document.forms['ADDAPPT'].location;
                if (document.forms['ADDAPPT'].locationCode) {
                    selectAppointmentLocationByName(document.forms['ADDAPPT'].locationCode, locSel);
                } else if (loc.nodeName === 'SELECT') {
                    for (c = 0; c < loc.length; c++) {
                        if (loc.options[c].innerHTML == locSel) {
                            loc.selectedIndex = c;
                            loc.style.backgroundColor = loc.options[loc.selectedIndex].style.backgroundColor;
                            break;
                        }
                    }
                } else if (loc.nodeName === "INPUT") {
                    document.forms['ADDAPPT'].location.value = locSel;
                }
            }


            $(document).ready(function () {

                var searchDemoUrl = "<%= request.getContextPath() %>/demographic/SearchDemographic";

                // Keeps #keyword and #demographic_no/#mrp in step and refreshes the patient
                // banners on every link: commits a highlighted row on blur/submit and
                // reconciles a hand-edited name (issue #3883). See
                // js/appointmentPatientLink.js for the semantics.
                var patientLink = CarlosAppointmentPatientLink.attach(document);

                $("#keyword").autocomplete({
                    source: function (req, res) {
                        $.ajax({
                            url: searchDemoUrl,
                            type: 'POST',
                            data: { jqueryJSON: 'true', activeOnly: 'true', term: req.term },
                            success: function (data) { res(data); },
                            error: function () { res([]); }
                        });
                    },
                    minLength: 2,

                    focus: function (event, ui) {
                        patientLink.highlight(ui.item);
                        return false;
                    },
                    select: function (event, ui) {
                        patientLink.commit(ui.item);
                        return false;
                    },
                    close: function (event) {
                        patientLink.menuClosed(event);
                    }
                })
                    .autocomplete("instance")._renderItem = function (ul, item) {
                    var $b = $("<b>").text(item.label || "");
                    var $div = $("<div>").append($b).append("<br>").append(document.createTextNode(item.provider || ""));
                    return $("<li>").append($div).appendTo(ul);
                };


                $.widget('custom.myselectmenu', $.ui.selectmenu, {

                    /**
                     * @see {@link https://api.jqueryui.com/selectmenu/#method-_renderItem}
                     */
                    _renderItem: function (ul, item) {
                        var $div = $("<div>");
                        var $header = $("<b>").text(item.label || "");
                        $div.append($header);
                        var dur = item.element.attr("data-dur");
                        if (dur && dur.length > 0) {
                            $div.append(document.createTextNode("\u00a0" + dur + "\u00a0"));
                            $div.append($("<span>").html("<fmt:message key='provider.preference.min'/>"));
                        }
                        var notesVal = item.element.attr("data-notes");
                        if (notesVal && notesVal.length > 0) {
                            $div.append($("<span>").html("&nbsp;&nbsp;"));
                            var $notesIcon = $("<span>").css("color", "gray").append(
                                $("<i>").addClass("fa-solid fa-pencil").attr("title", "<fmt:message key="Appointment.formNotes"/>:\u00a0" + notesVal)
                            );
                            $div.append($notesIcon);
                        }
                        $div.append($("<br>"));
                        var reasonVal = item.element.attr("data-reason");
                        if (reasonVal && reasonVal.length > 0) {
                            var $reasonIcon = $("<span>").css("color", "gray").append(
                                $("<i>").addClass("fa-solid fa-tags").attr("title", "<fmt:message key="Appointment.formReason"/>")
                            );
                            $div.append($reasonIcon).append($("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(reasonVal));
                        }
                        var resourcesVal = item.element.attr("data-resources");
                        if (resourcesVal && resourcesVal.length > 0) {
                            $div.append($("<br>"));
                            var $resourcesIcon = $("<span>").css("color", "gray").append(
                                $("<i>").addClass("fa-solid fa-gear").attr("title", "<fmt:message key="Appointment.formResources"/>")
                            );
                            $div.append($resourcesIcon).append($("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(resourcesVal));
                        }
                        var locVal = item.element.attr("data-loc");
                        if (locVal && locVal.length > 1) {
                            $div.append($("<br>"));
                            var $locIcon = $("<span>").css("color", "gray").append(
                                $("<i>").addClass("fa-solid fa-house").attr("title", "<fmt:message key="Appointment.formLocation"/>")
                            );
                            $div.append($locIcon).append($("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(locVal));
                        }
                        return $("<li>").append($div).appendTo(ul);
                    }
                });

                // Track the previous autofill separately from text entered by the user.
                document.getElementById('type').dataset.previousReason = $('#type option:selected').attr('data-reason') || '';
                document.getElementById('type').dataset.previousType = $('#type').val();
                // render custom selectmenu
                $('#type').myselectmenu({
                    change: function (event, data) {
                        label = data.item.value;
                        origReason = $("textarea[name='reason']").val();
                        reason = data.item.element.attr("data-reason");
                        var nextTypeReason = reason || '';
                        try {
                            reason = appointmentTypeReason(origReason, this.dataset.previousReason || '', nextTypeReason);
                        } catch (error) {
                            if (!(error instanceof RangeError)) throw error;
                            $(this).val(this.dataset.previousType).myselectmenu('refresh');
                            alert("<carlos:encode value="${typeReasonLengthError}" context="javaScriptBlock"/>");
                            return;
                        }
                        this.dataset.previousReason = nextTypeReason;
                        loc = data.item.element.attr("data-loc");
                        dur = data.item.element.attr("data-dur");
                        notes = data.item.element.attr("data-notes");
                        resources = data.item.element.attr("data-resources");
                        setType(label, reason, loc, dur, notes, resources);
                    }

                });


            });

            // stop javascript -->

        </script>

        <%

            SimpleDateFormat fullform = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            SimpleDateFormat inform = new SimpleDateFormat("yyyy-MM-dd");
            SimpleDateFormat outform = new SimpleDateFormat("EEE");

            java.util.Date apptDate;

            if (request.getParameter("year") == null || request.getParameter("month") == null || request.getParameter("day") == null) {
                Calendar cal = Calendar.getInstance();
                String sDay = String.valueOf(cal.get(Calendar.DATE));
                String sMonth = String.valueOf(cal.get(Calendar.MONTH) + 1);
                String sYear = String.valueOf(cal.get(Calendar.YEAR));
                String sTime = (request.getParameter("start_time") == null) ? "00:00AM" : request.getParameter("start_time");
                apptDate = fullform.parse(bFirstDisp ? (sYear + "-" + sMonth + "-" + sDay + " " + sTime) :
                        (request.getParameter("appointment_date") + " " + sTime));
            } else if (request.getParameter("start_time") == null) {
                apptDate = fullform.parse(bFirstDisp ? (request.getParameter("year") + "-" + request.getParameter("month") + "-" + request.getParameter("day") + " " + "00:00 AM") :
                        (request.getParameter("appointment_date") + " " + "00:00AM"));
            } else {
                apptDate = fullform.parse(bFirstDisp ? (request.getParameter("year") + "-" + request.getParameter("month") + "-" + request.getParameter("day") + " " + request.getParameter("start_time")) :
                        (request.getParameter("appointment_date") + " " + request.getParameter("start_time")));
            }


// Get localized pattern for UI
            DateTimeFormatter pattern2 = DateTimeFormatter.ofPattern("EEE").withLocale(request.getLocale());
// Convert Java Date to Java LocalDateTime
            LocalDateTime apptd = apptDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();

            //String dateString1 = outform.format(apptDate );
            String dateString1 = pattern2.format(apptd);
            String dateString2 = inform.format(apptDate);

            GregorianCalendar caltime = new GregorianCalendar();
            caltime.setTime(apptDate);
            caltime.add(GregorianCalendar.MINUTE, Integer.parseInt(duration) - 1);

            java.util.Date startTime = ConversionUtils.fromDateString(request.getParameter("start_time"), "HH:mm");
            java.util.Date endTime = ConversionUtils.fromDateString(caltime.get(Calendar.HOUR_OF_DAY) + ":" + caltime.get(Calendar.MINUTE), "HH:mm");

            List<Appointment> appts = appointmentDao.search_appt(apptDate, curProvider_no, startTime, endTime, startTime, endTime, startTime, endTime, Integer.parseInt((String) request.getSession().getAttribute("programId_oscarView")));

            long apptnum = appts.size() > 0 ? new Long(appts.size()) : 0;

            CarlosProperties props = CarlosProperties.getInstance();

            String timeoutSeconds = props.getProperty("appointment_locking_timeout", "0");
            int timeoutSecs = 0;
            try {
                timeoutSecs = Integer.parseInt(timeoutSeconds);
            } catch (NumberFormatException e) {/*empty*/}

            int hourInt = caltime.get(Calendar.HOUR_OF_DAY);
            String hour = String.valueOf(hourInt);
            if (hour.length() == 0)
                hour = "00";
            else if (hour.length() == 1)
                hour = "0" + hour;

            int minuteInt = caltime.get(Calendar.MINUTE);
            String minute = String.valueOf(minuteInt);
            if (minute.length() == 0)
                minute = "00";
            else if (minute.length() == 1)
                minute = "0" + minute;

            if (timeoutSecs > 0) {
        %>

        <script>
            var timers = new Array();

            $(document).ready(function () {

                $(window).on('beforeunload', function () {
                    cancelPageLock();
                });
                //cancel any page view/locks held by providers on clicking 'X'
                $("form#addappt").on("submit", function () {
                    $(window).off('beforeunload');
                });

                calculateEndTime();
                var endTime = document.forms[0].end_time.value;
                var startTime = document.forms[0].start_time.value;
                var apptDate = document.forms[0].appointment_date.value;
                updatePageLock(100, apptDate, startTime, endTime);
            });

            function checkPageLock() {
                document.getElementById('searchBtn').setAttribute('disabled', 'disabled');
                calculateEndTime();
                var endTime = document.forms[0].end_time.value;
                var startTime = document.forms[0].start_time.value;
                var apptDate = document.forms[0].appointment_date.value;
                updatePageLock(100, apptDate, startTime, endTime);

            }

            // A successful lock refresh must not undo a same-day group booking restriction.
            function updateBookingButtonVisibility(locked) {
                ['addButton', 'pasteButton', 'apptRepeatButton', 'groupButton'].forEach(function (id) {
                    var button = document.getElementById(id);
                    if (button) button.style.display = (locked && !haveLock) || groupBookingRestricted ? 'none' : '';
                });
            }

            function updatePageLock(timeout, apptDate, startTime, endTime) {

                for (var i = 0; i < timers.length; i++) {
                    clearTimeout(timers[i]);
                }

                haveLock = false;
                $.ajax({
                        type: "POST",
                        url: "<%=request.getContextPath()%>/PageMonitoringService",
                        data: {
                            method: "update",
                            page: "addappointment",
                            pageId: "<carlos:encode value='<%= curProvider_no %>' context="javaScriptBlock"/>|" + apptDate + "|" + startTime + "|" + endTime,
                            lock: true,
                            timeout: <%=timeoutSeconds%>,
                            cleanupExisting: true
                        },
                        dataType: 'json',
                        async: false,
                        success: function (data, textStatus) {
                            lockData = data;
                            var locked = false;
                            var lockedProviderName = '';
                            var providerNames = '';
                            haveLock = false;
                            $.each(data, function (key, val) {
                                if (val.locked) {
                                    locked = true;
                                    lockedProviderName = val.providerName;
                                }
                                if (val.locked == true && val.self == true) {
                                    haveLock = true;
                                }
                                if (providerNames.length > 0)
                                    providerNames += ",";
                                providerNames += val.providerName;

                            });

                            // Provider names come from the server: build the notice as text nodes and
                            // attributes, never as HTML.
                            var notice = document.getElementById('lock_notification');
                            var viewers = document.createElement('span');
                            viewers.setAttribute('title', providerNames);
                            viewers.textContent = 'Viewers:' + data.length;
                            if (locked) {
                                var lockedMark = document.createElement('span');
                                lockedMark.style.color = 'red';
                                lockedMark.setAttribute('title', lockedProviderName);
                                lockedMark.textContent = '\u00a0(locked)';
                                viewers.appendChild(lockedMark);
                            }
                            notice.replaceChildren(viewers);


                            updateBookingButtonVisibility(locked);
                            document.getElementById('searchBtn').removeAttribute('disabled');
                        }
                    }
                );

                timers.push(setTimeout(function () {
                    updatePageLock(5000, apptDate, startTime, endTime)
                }, timeout));
            }

            function cancelPageLock() {
                calculateEndTime();
                var endTime = document.forms[0].end_time.value;
                var startTime = document.forms[0].start_time.value;
                var apptDate = document.forms[0].appointment_date.value;

                for (var i = 0; i < timers.length; i++) {
                    clearTimeout(timers[i]);
                }

                $.ajax({
                    type: "POST",
                    url: "<%=request.getContextPath()%>/PageMonitoringService",
                    data: {
                        method: "cancel",
                        page: "addappointment",
                        pageId: "<carlos:encode value='<%= curProvider_no %>' context="javaScriptBlock"/>|" + apptDate + "|" + startTime + "|" + endTime
                    },
                    dataType: 'json',
                    async: false,
                    success: function (data, textStatus) {
                    }
                });
            }

        </script>

        <%
        } else {
        %>
        <script>
            function checkPageLock() { //don't do anything unless timeout/locking is enabled.
            }

            function cancelPageLock() { //don't do anything unless timeout/locking is enabled.
            }
        </script>

        <%
            }
            String deepcolor = apptnum == 0 ? "#E8E8E8" : "gold", weakcolor = apptnum == 0 ? "#f3f6f9" : "ivory";

            boolean bDnb = false;
            for (Appointment a : appts) {
                String apptName = a.getName();
                if (apptName.equalsIgnoreCase(DONOTBOOK)) bDnb = true;
            }


            // select providers lastname & firstname
            String pLastname = "";
            String pFirstname = "";
            Provider p = providerDao.getProvider(curProvider_no);
            if (p != null) {
                pLastname = p.getLastName();
                pFirstname = p.getFirstName();
            }
        %>

        <script>
            function parseSearch() {
                // sane defaults
                document.forms['ADDAPPT'].displaymode.value = 'Search ';
                document.getElementById("search_mode").value = 'search_name';

                var keyObj = document.forms['ADDAPPT'].keyword;
                var keyVal = keyObj.value.trim();
                keyObj.value = keyVal;

                // start with the loosest pattern
                // address pattern 293 Meridian
                const reAddr = /^\d{1,9}[\s]\w*/;
                if (reAddr.exec(keyVal)) {
                    document.getElementById("search_mode").value = "search_address";
                }

                // hin OHIP 10 didgits  MSP 9 didgits Regie 4 alpha + 8 digits
                const reHIN = /^\d{9,10}$/;
                if (reHIN.exec(keyVal)) {
                    document.getElementById("search_mode").value = "search_hin";
                }
                const reRegie = /^[A-Z]{4}\d{8}$/;
                if (reRegie.exec(keyVal)) {
                    document.getElementById("search_mode").value = "search_hin";
                }

                //phone xxx-xxx-xxxx with varying delimiters
                const rePhone = /^\d{3}[-\s.]\d{3}[-\s.]\d{4}$/;
                if (rePhone.exec(keyVal)) {
                    const area = keyVal.substring(0, 3);
                    const p1 = keyVal.substring(4, 7);
                    const p2 = keyVal.substring(8);
                    const phone = area + "-" + p1 + "-" + p2;
                    keyObj.value = phone;
                    document.getElementById("search_mode").value = "search_phone";
                }

                // Reject date-shaped invalid input before handing it to the picker.
                // Ordinary names and street addresses remain general searches.
                const dob = /^[0-9]{8}$/.test(keyVal)
                    ? CarlosDobSearch.format(keyVal) : keyVal.replace(/[/. ]/g, '-');
                if (CarlosDobSearch.isValid(dob)) {
                    keyObj.value = dob;
                    document.getElementById("search_mode").value = "search_dob";
                } else if (/^[0-9%./ -]+$/.test(keyVal)
                        && (/^(?:[0-9]{4}|%)(?:[-/. ]|$)/.test(keyVal) || /^[0-9]{8}$/.test(keyVal))) {
                    alert('${carlos:forJavaScript(dobFormatMessage)}');
                    return false;
                }

                //swipe pattern
                if (/^%b610054[0-9]{10}/.test(keyVal)) {
                    keyObj.value = keyVal.substring(8, 18);
                    document.getElementById("search_mode").value = "search_hin";
                }
                return true;
            }

            function locale() {
                // add style for multisites location
                var loc = document.forms['ADDAPPT'].location;
                if (loc && loc.nodeName.toUpperCase() === 'SELECT') {
                    var selectedLocation = loc.options[loc.selectedIndex];
                    // A provider may have no active site assignments; initialization must continue.
                    if (selectedLocation) loc.style.backgroundColor = selectedLocation.style.backgroundColor;
                }
            }

        </script>
    </head>
    <body onLoad="setfocus(); moveAppt(); locale(); updateTime();">
        <c:if test="${not empty appointmentValidationErrors}">
            <div class="alert alert-danger" role="alert">
                <c:forEach var="error" items="${appointmentValidationErrors}"><p>${carlos:forHtml(error)}</p></c:forEach>
            </div>
        </c:if>

    <div class="container">
        <% if (timeoutSecs > 0) { %>
        <div id="lock_notification">
            <span title="">Viewers: N/A</span>
        </div>
        <% } %>
        <%
            String patientStatus = "";
            String rosterStatus = "";
            String disabled = "";
            String address = "";
            String province = "";
            String city = "";
            String postal = "";
            String phone = "";
            String phone2 = "";
            String email = "";
            String hin = "";
            String dob = "";
            String sex = "";
            String alert = "";

            //to show Alert msg

            boolean bMultipleSameDayGroupAppt = false;
            String displayStyle = "display:none";
            String myGroupNo = providerPreference.getMyGroupNo();

            if (props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {

                String demographicNo = request.getParameter("demographic_no");

                if (!bFirstDisp && (demographicNo != null) && (!demographicNo.equals(""))) {


                    appts = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(demographicNo), apptDate);

                    long numSameDayGroupAppts = appts.size() > 0 ? new Long(appts.size()) : 0;
                    bMultipleSameDayGroupAppt = (numSameDayGroupAppts > 0);
                }

                if (bMultipleSameDayGroupAppt) {
                    displayStyle = "display:block";
                }
            }
        %>
        <div id="jsAlertBanner" class="alert alert-danger alert-dismissible" style="<%= appointmentTextRetry ? "" : "display:none" %>" role="alert">
            <span id="jsAlertText"><c:if test="${appointmentTextRetry}">
                <fmt:message key="${appointmentTextLabelKey}" var="appointmentTextLabel"/>
                <fmt:message key="${appointmentTextMessageKey}" var="appointmentTextMessage">
                    <fmt:param value="${appointmentTextLabel}"/>
                    <fmt:param value="${appointmentTextMaximum}"/>
                </fmt:message>
                <carlos:encode value="${appointmentTextMessage}"/>
            </c:if></span>
            <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
        </div>
        <div id="tooManySameDayGroupApptWarning" style="<%=displayStyle%>">
            <div class="alert alert-danger alert-dismissible" role="alert">
                <h4><fmt:message key='appointment.addappointment.titleMultipleGroupDayBooking'/></h4>
                <fmt:message key='appointment.addappointment.MultipleGroupDayBooking'/>
                <button type="button" class="btn-close" onclick="document.getElementById('tooManySameDayGroupApptWarning').style.display='none'" aria-label="Close"></button>
            </div>
        </div>
        <%
            if (!bFirstDisp && request.getParameter("demographic_no") != null && !request.getParameter("demographic_no").equals("")) {
                Demographic d = demographicDao.getDemographic(request.getParameter("demographic_no"));
                if (d != null) {
                    patientStatus = d.getPatientStatus();
                    address = d.getAddress();
                    city = d.getCity();
                    province = d.getProvince();
                    postal = d.getPostal();
                    phone = d.getPhone();
                    phone2 = d.getPhone2();
                    email = d.getEmail();
                    String year_of_birth = d.getYearOfBirth();
                    String month_of_birth = d.getMonthOfBirth();
                    String date_of_birth = d.getDateOfBirth();
                    dob = "(" + year_of_birth + "-" + month_of_birth + "-" + date_of_birth + ")";
                    sex = d.getSex();
                    hin = d.getHin();
                    String ver = d.getVer();
                    hin = hin + " " + ver;

                    DemographicCust demographicCust = demographicCustDao.find(Integer.parseInt(request.getParameter("demographic_no")));
                    if (demographicCust != null) alert = demographicCust.getAlert();

                    if (patientStatus == null || patientStatus.equalsIgnoreCase("AC")) {
                        patientStatus = "";
                    } else if (patientStatus.equalsIgnoreCase("FI") || patientStatus.equalsIgnoreCase("DE") || patientStatus.equalsIgnoreCase("IN")) {
                        disabled = "disabled";
                    }

                    rosterStatus = d.getRosterStatus();
                    if ("NR".equalsIgnoreCase(rosterStatus == null ? "" : rosterStatus.trim())) {
                        rosterStatus = d.getRosterStatusDisplay(io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));
                    } else if (rosterStatus == null || rosterStatus.equalsIgnoreCase("RO")) {
                        rosterStatus = "";
                    }
                }
            }
        %>
        <%-- Patient status banner: always rendered so JavaScript can show/hide when patient is selected via autocomplete --%>
        <%
            String statusExp = "Patient status codes: null-undefined, IN-inactive, ID-deceased, OP-out patient, NR-not signed, FS-fee for service, TE-terminated, SP-self pay, TP-third party.\nEnrolment status codes: RO-rostered, NR-not rostered, TE-terminated, FS-fee for service.";
            boolean showStatusBanner = !patientStatus.equals("") || !rosterStatus.equals("");
        %>
        <fmt:message key="Appointment.msgRosterStatus" var="rosterStatusLabel"/>
        <fmt:message key="demographic.enrollementhistory.notrostered" var="rosterNotRosteredLabel"/>
        <div id="patientStatusBanner" class="alert alert-info alert-dismissible"
             title='<carlos:encode value='<%= statusExp %>' context="htmlAttribute"/>'
             data-roster-label="${carlos:forHtmlAttribute(rosterStatusLabel)}"
             data-roster-not-rostered="${carlos:forHtmlAttribute(rosterNotRosteredLabel)}"
             style="<%= showStatusBanner ? "" : "display:none" %>" role="alert">
            <span id="patientStatusText"><carlos:encode value='<%= patientStatus %>' context="html"/>&nbsp;<fmt:message key="Appointment.msgRosterStatus"/>:&nbsp;<carlos:encode value='<%= rosterStatus %>' context="html"/></span>
            <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
        </div>
        <%-- Patient alert banner: always rendered so JavaScript can show/hide it when patient is selected via autocomplete --%>
        <div id="patientAlertBanner" class="alert alert-warning alert-dismissible"<%= (alert == null || alert.isEmpty()) ? " style=\"display:none\"" : "" %> role="alert">
            <span id="patientAlertText"><carlos:encode value='<%= alert != null ? alert : "" %>' context="html"/></span>
            <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
        </div>
        <%


            if (apptnum != 0) {

        %>
        <div class="alert alert-danger alert-dismissible" role="alert">
            <h4><fmt:message key='appointment.addappointment.msgDoubleBooking'/></h4>
            <%
                if (bDnb) out.println("<br/>You CANNOT book an appointment on this time slot.");
            %>
            <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
        </div>


        <% } %>

        <% if (billingRecommendations.size() > 0) { %>
        <table width="100%" class="alert alert-info">
            <% for (String recommendation : billingRecommendations) { %>
            <tr>
                <td><carlos:encode value='<%= recommendation %>' context="html"/>
                </td>
            </tr>
            <% } %>
        </table>
        <% } %>

        <form name="ADDAPPT" id="addappt" method="post"
              action="<%=request.getContextPath()%>/appointment/AddRecord"
              onsubmit="return(onAdd())"
              data-appointment-too-long="${carlos:forHtmlAttribute(appointmentTextTooLong)}"
              data-appointment-invalid="${carlos:forHtmlAttribute(appointmentTextInvalidUnicode)}"
              data-appointment-name="${carlos:forHtmlAttribute(appointmentTextName)}"
              data-appointment-reason="${carlos:forHtmlAttribute(appointmentTextReason)}"
              data-appointment-notes="${carlos:forHtmlAttribute(appointmentTextNotes)}"
              data-appointment-resources="${carlos:forHtmlAttribute(appointmentTextResources)}">
            <input type="hidden" name="displaymode" value="">
            <input type="hidden" name="year" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("year")) %>' context="htmlAttribute"/>">
            <input type="hidden" name="month" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("month")) %>' context="htmlAttribute"/>">
            <input type="hidden" name="day" value="<carlos:encode value='<%= io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("day")) %>' context="htmlAttribute"/>">
            <input type="hidden" name="fromAppt" value="1">
            <%-- One booking per rendering (issue #4225): a repeat of this form ends as its first save did. --%>
            <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
                   value="<carlos:encode value='<%= (appointmentTextRetry && request.getParameter(FormSubmissionGuard.PARAMETER) != null) ? request.getParameter(FormSubmissionGuard.PARAMETER) : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_ADD, null) %>' context="htmlAttribute"/>">


            <div class="page-header-bar time" id="header">
                <h4 class="page-header-title">
                    &nbsp;<% if (isMobileOptimized) { %><fmt:message key="appointment.addappointment.msgMainLabelMobile"/>
                    <% } else { %><fmt:message key="appointment.addappointment.msgMainLabel"/>
                    <% out.println("(" + SafeEncode.forHtmlContent(pFirstname) + " " + SafeEncode.forHtmlContent(pLastname) + ")"); %>
                    <% } %>
                </h4>
            </div>
            <div class="bg-light border rounded p-2">
                <div class="row">
                    <%-- Left column: Date, Time, Duration, Patient, Reason, Location, Creator --%>
                    <div class="col-md-6">
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="appointment_date"><fmt:message key="Appointment.formDate"/>&nbsp;<span style="color:brown;">(<%=dateString1%>)</span>:</label>
                            <div class="col-sm-8">
                                <input type="date" class="form-control form-control-sm" name="appointment_date" id="appointment_date"
                                       value="<%=dateString2%>"
                                       onChange="checkDateTypeIn(this);checkPageLock()">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="start_time"><fmt:message key="Appointment.formStartTime"/>:</label>
                            <div class="col-sm-8">
                                <input type="time" name="start_time" id="start_time" class="form-control form-control-sm"
                                       value='<carlos:encode value='<%= request.getParameter("start_time") == null ? "" : request.getParameter("start_time") %>' context="htmlAttribute"/>'<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                       onChange="checkTimeTypeIn(this);checkPageLock();updateTime()">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="duration"><fmt:message key="Appointment.formDuration"/>:</label>
                            <div class="col-sm-8">
                                <input type="number" name="duration" id="duration" class="form-control form-control-sm"
                                       value="<carlos:encode value='<%= duration %>' context="htmlAttribute"/>" onChange="checkPageLock()" onblur="calculateEndTime();">
                                <input type="hidden" name="end_time"
                                       value='<carlos:encode value='<%= request.getParameter("end_time") == null ? "" : request.getParameter("end_time") %>' context="htmlAttribute"/>'<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                                       onChange="checkTimeTypeIn(this)">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="keyword">
                                Patient:
                                <fmt:message key="Appointment.doNotBook" var="doNotBookMsg"/>
                                <input type="button" value="(${carlos:forHtmlAttribute(doNotBookMsg)})"
                                   class="btn btn-link btn-sm p-0" onclick="onNotBook();">
                            </label>
                            <div class="col-sm-8">
                                <div class="input-group input-group-sm">
                                <%
                                    String name = "";
                                    if (appointmentTextRetry) {
                                        name = StringUtils.defaultString(request.getParameter("keyword"));
                                    } else if (!bFirstDisp || bFromWL) {
                                        // Prefer server-side DB lookup over any name transmitted via URL to avoid PHI exposure.
                                        // When demographic_no is present, resolve the patient name directly from the database.
                                        String demoNoForName = StringUtils.trimToNull(request.getParameter("demographic_no"));
                                        if (demoNoForName != null) {
                                            try {
                                                // demographicDao is declared in the outer scriptlet scope (line ~157) — do not redeclare
                                                Demographic demForName = demographicDao.getDemographic(demoNoForName);
                                                if (demForName != null) {
                                                    // Build name from individual fields to guard against null values
                                                    // (getFullName() concatenates raw DB values and can produce "null, null")
                                                    String ln = StringUtils.defaultString(demForName.getLastName()).trim();
                                                    String fn = StringUtils.defaultString(demForName.getFirstName()).trim();
                                                    // "Last,First", as Edit Appointment shows it and Add stores it for a linked
                                                    // patient (AppointmentAddRecord2Action): the box shows what will be saved.
                                                    if (!ln.isEmpty() || !fn.isEmpty()) {
                                                        name = ln.isEmpty() ? fn : fn.isEmpty() ? ln : ln + "," + fn;
                                                    }
                                                }
                                            } catch (Exception lookupEx) {
                                                MiscUtils.getLogger().warn("addappointment.jsp: could not resolve patient name for demographic_no={}", demoNoForName, lookupEx);
                                            }
                                        }
                                        // Fallback: use session attribute (set by other appointment workflows)
                                        if (name.isEmpty()) {
                                            name = String.valueOf(session.getAttribute("appointmentname") == null ? "" : session.getAttribute("appointmentname"));
                                        }
                                    }
                                %>
                                    <% if (request.getAttribute("appointmentValidationErrors") != null) name = StringUtils.defaultString(request.getParameter("keyword")); %>
                                    <input type="hidden" name="demographic_no" id="demographic_no"
                                           value='<%=(bFirstDisp && !bFromWL) ? "" : SafeEncode.forHtmlAttribute(StringUtils.defaultString(request.getParameter("demographic_no")))%>'>
                                    <fmt:message key="Appointment.formNamePlaceholder" var="formNamePlaceholderMsg"/>
                                    <fmt:message key="appointment.addappointment.btnSearch" var="btnSearchMsg"/>
                                    <input type="text" name="keyword" data-code-point-maxlength="255" id="keyword" maxlength="510" class="form-control form-control-sm"
                                        value="<carlos:encode value='<%= name %>' context="htmlAttribute"/>"
                                        placeholder="${carlos:forHtmlAttribute(formNamePlaceholderMsg)}">
                                    <button type="submit" name="searchBtn" id="searchBtn" class="btn btn-secondary btn-sm"
                                           formaction="<%=request.getContextPath()%>/demographic/DemographicSearch"
                                           onclick="if (!parseSearch()) return false; document.forms['ADDAPPT'].displaymode.value='Search ';"
                                           title="${carlos:forHtmlAttribute(btnSearchMsg)}"><i class="fa-solid fa-magnifying-glass"></i></button>
                                </div>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="reasonCode" id="apptReasonLabel"><fmt:message key="Appointment.formReason"/>:</label>
                            <div class="col-sm-8">
                                <select name="reasonCode" id="reasonCode" class="form-select form-select-sm">
                                    <c:choose>
                                        <c:when test="${ not empty reasonCodes  }">
                                            <c:forEach items="${ reasonCodes.items }" var="reason">
                                                <c:if test="${ reason.active }">
                                                    <option value="${ reason.id }" id="${ reason.value }">
                                                        ${carlos:forHtml(reason.label)}
                                                    </option>
                                                </c:if>
                                            </c:forEach>
                                        </c:when>
                                        <c:otherwise>
                                            <option value="-1">Other</option>
                                        </c:otherwise>
                                    </c:choose>
                                </select>
                                <fmt:message key="Appointment.formReason" var="formReasonMsg"/>
                                <label for="reason" class="visually-hidden"><fmt:message key="Appointment.formReason"/></label>
                                <textarea id="reason" name="reason" data-code-point-maxlength="80" class="form-control form-control-sm mt-1" rows="2"
                                          style="resize:none;"
                                          placeholder="${carlos:forHtmlAttribute(formReasonMsg)}"
                                          maxlength="160"><%=bFirstDisp ? "" : (request.getParameter("reason") == null || "".equals(request.getParameter("reason"))) ? "" : SafeEncode.forHtmlContent(io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("reason")))%></textarea>
                            </div>
                        </div>
                        <%
                            boolean bMoreAddr = bMultisites ? true : props.getProperty("scheduleSiteID", "").equals("") ? false : true;
                            String tempLoc = "";
                            if (bFirstDisp && bMoreAddr) {
                                tempLoc = (new JdbcApptImpl()).getLocationFromSchedule(dateString2, curProvider_no);
                            }
                            String loc = bFirstDisp ? tempLoc : request.getParameter("location");
                            String colo = bMultisites
                                    ? ApptUtil.getColorFromLocation(sites, loc)
                                    : bMoreAddr ? ApptUtil.getColorFromLocation(props.getProperty("scheduleSiteID", ""), props.getProperty("scheduleSiteColor", ""), loc) : "white";
                        %>
                        <div class="mb-2 row">
                            <%-- The label names whichever location control this clinic's setup shows. --%>
                            <label class="col-sm-4 col-form-label" for="<%= bMultisites ? "location" : locationEnabled ? "locationSite" : locationMode ? "locationCode" : "locationText" %>"
                                   id="apptLocationLabel"><fmt:message key="Appointment.formLocation"/>:</label>
                            <div class="col-sm-8">
                                <% if (bMultisites) { %>
                                <%
                                    // Validate CSS color values to prevent CSS injection: allow hex (#rgb or #rrggbb) or alpha-only named colors
                                    java.util.regex.Pattern cssColorPattern = java.util.regex.Pattern.compile("^#[0-9A-Fa-f]{3}([0-9A-Fa-f]{3})?$|^[a-zA-Z]+$");
                                    String safeColoAttr = (colo != null && cssColorPattern.matcher(colo).matches()) ? SafeEncode.forHtmlAttribute(colo) : "";
                                %>
                                <select id="location" class="form-select form-select-sm" name="location" aria-labelledby="apptLocationLabel"
                                        style="background-color: <%=safeColoAttr%>"
                                        onchange='locale()'>
                                    <% for (Site s : sites) {
                                        String safeBgColorAttr = (s.getBgColor() != null && cssColorPattern.matcher(s.getBgColor()).matches()) ? SafeEncode.forHtmlAttribute(s.getBgColor()) : "";
                                    %>
                                    <option value="<carlos:encode value='<%= s.getName() %>' context="htmlAttribute"/>"
                                            class="<carlos:encode value='<%= s.getShortName() %>' context="htmlAttribute"/>"
                                            style="background-color: <%=safeBgColorAttr%>" <%=s.getName().equals(loc) ? "selected" : "" %>><carlos:encode value='<%= s.getName() %>' context="html"/>
                                    </option>
                                    <% } %>
                                </select>
                                <% } else if (locationEnabled) { %>
                                <select id="locationSite" aria-labelledby="apptLocationLabel" name="location" class="form-select form-select-sm">
                                    <%
                                        String sessionLocation = "";
                                        ProgramProvider programProvider = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
                                        if (programProvider != null && programProvider.getProgram() != null) {
                                            sessionLocation = programProvider.getProgram().getId().toString();
                                        }
                                        if (programs != null && !programs.isEmpty()) {
                                            for (Program program : programs) {
                                                String description = StringUtils.isBlank(program.getLocation()) ? program.getName() : program.getLocation();
                                    %>
                                    <option value="<%=program.getId()%>" <%=program.getId().toString().equals(sessionLocation) ? "selected='selected'" : ""%>><carlos:encode value='<%= description %>' context="html"/>
                                    </option>
                                    <% }
                                    }
                                    %>
                                </select>
                                <% } else if (locationMode) {
                                    // A re-render (patient search) starts on what the form posted, as an option value.
                                    // The hidden location field carries a pasted legacy name, which stays offered.
                                    // The posted item stays offered even if it was disabled meanwhile (marked inactive),
                                    // so the choice is kept and the save is refused visibly, not dropped silently.
                                    AppointmentLocationList.Choice postedLocation = AppointmentLocationList.Choice.posted(
                                            bFirstDisp ? null : request.getParameter("locationCode"),
                                            bFirstDisp ? null : request.getParameter("location"));
                                %>
                                <appt:locationSelect choices="<%= appointmentLocations.getChoices(postedLocation.code()) %>"
                                                     selected="<%= postedLocation.value() %>" legacy="<%= postedLocation.legacy() %>"
                                                     selectId="locationCode" labelledBy="apptLocationLabel"
                                                     cssClass="form-select form-select-sm"/>
                                <% } else { %>
                                <input type="text" id="locationText" aria-labelledby="apptLocationLabel" name="location" value="<carlos:encode value='<%= loc != null ? loc : "" %>' context="htmlAttribute"/>" class="form-control form-control-sm">
                                <% } %>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="user_id"><fmt:message key="Appointment.formCreator"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="user_id" name="user_id" class="form-control form-control-sm"
                                       value='<%=bFirstDisp?(SafeEncode.forHtmlAttribute(userlastname)+", "+SafeEncode.forHtmlAttribute(userfirstname)):(request.getParameter("user_id") == null || "".equals(request.getParameter("user_id")))?"Unknown":SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("user_id")))%>'
                                       readonly="readonly">
                            </div>
                        </div>
                        <% if (pros.isPropertyActive("mc_number")) { %>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="appt_mc_number"><fmt:message key="Appointment.formMC"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="appt_mc_number" name="appt_mc_number" class="form-control form-control-sm"/>
                            </div>
                        </div>
                        <% } %>
                    </div>

                    <%-- Right column: Status, Type, Doctor, Notes, Resources, DateTime, Critical, Email --%>
                    <div class="col-md-6">
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="status" id="apptStatusLabel"><fmt:message key="Appointment.formStatus"/>:</label>
                            <div class="col-sm-8">
                                <% if (statusEditable) { %>
                                <select id="status" class="form-select form-select-sm" name="status" style="background-color:<carlos:encode value='<%= (allStatus.get(0)).getColor() %>' context="htmlAttribute"/>" onchange='this.style.backgroundColor=this.options[this.selectedIndex].style.backgroundColor'>
                                    <% for (int i = 0; i < allStatus.size(); i++) { %>
                                    <option class="<carlos:encode value='<%= (allStatus.get(i)).getStatus() %>' context="htmlAttribute"/>"
                                            style="background-color:<carlos:encode value='<%= (allStatus.get(i)).getColor() %>' context="htmlAttribute"/>"
                                            value="<carlos:encode value='<%= (allStatus.get(i)).getStatus() %>' context="htmlAttribute"/>"
                                            <%=(allStatus.get(i)).getStatus().equals(request.getParameter("status")) ? "SELECTED" : ""%>><carlos:encode value='<%= (allStatus.get(i)).getDescription() %>' context="html"/>
                                    </option>
                                    <% } %>
                                </select>
                                <% } else { %>
                                <input type="text" id="statusText" aria-labelledby="apptStatusLabel" name="status" class="form-control form-control-sm"
                                       value='<carlos:encode value='<%= bFirstDisp ? "t" : (request.getParameter("status") == null ? "" : request.getParameter("status")) %>' context="htmlAttribute"/>'>
                                <% } %>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="type"><fmt:message key="Appointment.formType"/>:</label>
                            <div class="col-sm-8">
                                <select class="form-select form-select-sm" name="type" id="type"
                                        title="<fmt:message key="billing.billingCorrection.msgSelectVisitType"/>">
                                <option data-dur="" data-reason=""></option>
                                <% AppointmentTypeDao appDao = SpringUtils.getBean(AppointmentTypeDao.class);
                                    List<AppointmentType> types = appDao.listAll();
                                    // The type chosen before a patient search or a new patient's save comes back
                                    // with the form; it was dropped, and the booking saved with no type (#6921).
                                    String postedType = StringUtils.trimToEmpty(request.getParameter("type"));
                                    boolean postedTypeListed = postedType.isEmpty();
                                    for (AppointmentType listed : types) {
                                        postedTypeListed |= postedType.equalsIgnoreCase(listed.getName());
                                    }
                                    if (!postedTypeListed) {
                                %>
                                    <option selected data-dur="" data-reason="" value="<carlos:encode value='<%= postedType %>' context="htmlAttribute"/>"><carlos:encode value='<%= postedType %>' context="html"/></option>
                                <%
                                    }
                                    for (int j = 0; j < types.size(); j++) {
                                %>
                                    <option data-dur="<%= types.get(j).getDuration() %>"
                                            data-reason="<carlos:encode value='<%= types.get(j).getReason() %>' context="htmlAttribute"/>"
                                            data-loc="<carlos:encode value='<%= types.get(j).getLocation() %>' context="htmlAttribute"/>"
                                            data-notes="<carlos:encode value='<%= types.get(j).getNotes() %>' context="htmlAttribute"/>"
                                            data-resources="<carlos:encode value='<%= types.get(j).getResources() %>' context="htmlAttribute"/>"
                                            <% if (postedType.equalsIgnoreCase(types.get(j).getName())) { %>selected<% } %>>
                                        <carlos:encode value='<%= types.get(j).getName() %>' context="html"/>
                                    </option>
                                <% } %>
                                </select>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="mrp"><fmt:message key="Appointment.formDoctor"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="mrp" class="form-control form-control-sm"
                                       value="<%=bFirstDisp ? "" : SafeEncode.forHtmlAttribute(providerBean.getProperty(curDoctor_no,""))%>" readonly="readonly">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="notes"><fmt:message key="Appointment.formNotes"/>:</label>
                            <div class="col-sm-8">
                                <fmt:message key="Appointment.formNotes" var="formNotesMsg"/>
                                <textarea id="notes" class="form-control form-control-sm" name="notes" rows="2" style="resize:none;"
                                          placeholder="${carlos:forHtmlAttribute(formNotesMsg)}"
                                          maxlength="65536" data-max-codepoints="32768"><%=bFirstDisp ? "" : SafeEncode.forHtmlContent(StringUtils.defaultString(request.getParameter("notes")))%></textarea>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="resources"><fmt:message key="Appointment.formResources"/>:</label>
                            <div class="col-sm-8">
                                <input type="text" id="resources" name="resources" data-code-point-maxlength="255" class="form-control form-control-sm"
                                       value='<%=bFirstDisp?"":"".equals(request.getParameter("resources"))?"": SafeEncode.forHtmlAttribute(StringUtils.defaultString(request.getParameter("resources")))%>'>
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <span class="col-sm-4 col-form-label"><fmt:message key="Appointment.formDateTime"/>:</span>
                            <div class="col-sm-8">
                                <%
                                    GregorianCalendar now = new GregorianCalendar();
                                    GregorianCalendar cal = (GregorianCalendar) now.clone();
                                    cal.add(GregorianCalendar.DATE, 1);
                                    String strDateTime = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DAY_OF_MONTH) + " "
                                            + now.get(Calendar.HOUR_OF_DAY) + ":" + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);
                                    LocalDateTime create = now.toZonedDateTime().toLocalDateTime();
                                    DateTimeFormatter pattern = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(request.getLocale()).withZone(ZoneId.systemDefault());
                                %>
                                <input type="hidden" name="createdatetime" value="<%=strDateTime%>">
                                <span class="form-control-plaintext form-control-sm"><%=create.format(pattern)%></span>
                                <input type="hidden" name="provider_no" value="<carlos:encode value='<%= curProvider_no %>' context="htmlAttribute"/>">
                                <input type="hidden" name="dboperation" value="search_titlename">
                                <input type="hidden" name="creator"
                                       value='<%=SafeEncode.forHtmlAttribute(userlastname)+", "+SafeEncode.forHtmlAttribute(userfirstname)%>'>
                                <input type="hidden" name="remarks" value="">
                            </div>
                        </div>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="urgency">
                                <fmt:message key="Appointment.formCritical"/>
                                <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" fill="currentColor" class="bi bi-shield-exclamation" viewBox="0 0 16 16">
                                    <path d="M5.338 1.59a61 61 0 0 0-2.837.856.48.48 0 0 0-.328.39c-.554 4.157.726 7.19 2.253 9.188a10.7 10.7 0 0 0 2.287 2.233c.346.244.652.42.893.533q.18.085.293.118a1 1 0 0 0 .101.025 1 1 0 0 0 .1-.025q.114-.034.294-.118c.24-.113.547-.29.893-.533a10.7 10.7 0 0 0 2.287-2.233c1.527-1.997 2.807-5.031 2.253-9.188a.48.48 0 0 0-.328-.39c-.651-.213-1.75-.56-2.837-.855C9.552 1.29 8.531 1.067 8 1.067c-.53 0-1.552.223-2.662.524zM5.072.56C6.157.265 7.31 0 8 0s1.843.265 2.928.56c1.11.3 2.229.655 2.887.87a1.54 1.54 0 0 1 1.044 1.262c.596 4.477-.787 7.795-2.465 9.99a11.8 11.8 0 0 1-2.517 2.453 7 7 0 0 1-1.048.625c-.28.132-.581.24-.829.24s-.548-.108-.829-.24a7 7 0 0 1-1.048-.625 11.8 11.8 0 0 1-2.517-2.453C1.928 10.487.545 7.169 1.141 2.692A1.54 1.54 0 0 1 2.185 1.43 63 63 0 0 1 5.072.56"></path>
                                    <path d="M7.001 11a1 1 0 1 1 2 0 1 1 0 0 1-2 0M7.1 4.995a.905.905 0 1 1 1.8 0l-.35 3.507a.553.553 0 0 1-1.1 0z"></path>
                                </svg>:
                            </label>
                            <div class="col-sm-8">
                                <div class="form-check mt-1">
                                    <input type="checkbox" class="form-check-input" id="urgency" name="urgency" value="critical">
                                </div>
                            </div>
                        </div>
                        <%-- #5887: the same switch as the reminder job (yes, true or on). --%>
                        <% if (pros.isPropertyActive("emailApptReminder")) { %>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="emailPt"><fmt:message key="Appointment.formEmailReminder"/>:</label>
                            <div class="col-sm-8">
                                <div class="form-check mt-1">
                                    <%-- #5887: emailPtShown tells the action the box was on this form. --%>
                                    <input type="checkbox" class="form-check-input" name="emailPt" id="emailPt" value="email reminder"
                                           <% if (io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isTicked(request)) { %>checked<% } %>>
                                    <input type="hidden" name="emailPtShown" value="1">
                                </div>
                            </div>
                        </div>
                        <% } %>
                        <%-- #884: the Text Reminder box, on the switch the reminder job reads for texts. smsPtShown
                             plays the part emailPtShown plays for the email box. --%>
                        <% if (pros.isPropertyActive(io.github.carlos_emr.carlos.appointment.reminder.SmsReminderChannel.ENABLED_PROPERTY)) { %>
                        <div class="mb-2 row">
                            <label class="col-sm-4 col-form-label" for="smsPt"><fmt:message key="Appointment.formTextReminder"/>:</label>
                            <div class="col-sm-8">
                                <div class="form-check mt-1">
                                    <input type="checkbox" class="form-check-input" name="smsPt" id="smsPt" value="text reminder"
                                           <% if (io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isTicked(request,
                                                   io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel.SMS)) { %>checked<% } %>>
                                    <input type="hidden" name="smsPtShown" value="1">
                                </div>
                            </div>
                        </div>
                        <% } %>
                    </div>
                </div>
                <input type="hidden" name="orderby" value="last_name, first_name">
                <%
                    String searchMode = request.getParameter("search_mode");
                    if (searchMode == null || searchMode.isEmpty()) {
                        searchMode = CarlosProperties.getInstance().getProperty("default_search_mode", "search_name");
                    }
                %>
                <input type="hidden" name="search_mode" id="search_mode" value="<carlos:encode value='<%= searchMode %>' context="htmlAttribute"/>">
                <input type="hidden" name="originalpage"
                       value="<%=request.getContextPath() %>/appointment/addappointment">
                <input type="hidden" name="limit1" value="0">
                <input type="hidden" name="limit2" value="5">
                <input type="hidden" name="ptstatus" value="active">
                <input type="hidden" name="outofdomain"
                       value="<%=CarlosProperties.getInstance().getProperty("pmm.client.search.outside.of.domain.enabled","true")%>">
                <!--input type="hidden" name="displaymode" value="Search " -->


                <%String demoNo = request.getParameter("demographic_no");%>
                <div>


                    <% if (!(bDnb || bMultipleSameDayGroupAppt)) { %>

                    <% if (!props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {%>
                    <input type="submit" id="addButton" class="btn btn-primary"
                           formaction="<%=request.getContextPath()%>/appointment/AddRecord"
                           onclick="document.forms['ADDAPPT'].displaymode.value='Add Appointment'"
                           value="<% if (isMobileOptimized) { %><fmt:message key="appointment.addappointment.btnAddAppointmentMobile"/>
                   <% } else { %><fmt:message key="appointment.addappointment.btnAddAppointment"/><% } %>"
                            <%=disabled%>>
                    <input type="submit" id="groupButton" class="btn btn-primary"
                           formaction="<%=request.getContextPath()%>/appointment/appointmentgrouprecords"
                           onclick="document.forms['ADDAPPT'].displaymode.value='Group Appt'"
                           value="<fmt:message key="appointment.addappointment.btnGroupAppt"/>"
                            <%=disabled%>>
                    <% }
                    %><% } %>

                    <%
                        if (bFirstDisp && apptObj != null) {

                            long numSameDayGroupApptsPaste = 0;

                            if (props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {
                                String[] sqlParam = new String[3];
                                sqlParam[0] = myGroupNo; //schedule group


                                //convert empty string to placeholder demographic number "0" to prevent NumberFormatException when cutting/copying an empty appointmnet.
                                if (StringUtils.isBlank(apptObj.getDemographic_no())) {
                                    apptObj.setDemographic_no("0");//demographic numbers start at 1
                                }
                                sqlParam[1] = apptObj.getDemographic_no();
                                sqlParam[2] = dateString2;
                                appts = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(apptObj.getDemographic_no()), apptDate);
                                numSameDayGroupApptsPaste = appts.size() > 0 ? new Long(appts.size()) : 0;
                            }
                    %>
                    <input type="button" id="pasteButton" value="Paste" class="btn btn-secondary"
                           onclick="pasteAppt(<%=(numSameDayGroupApptsPaste > 0)%>);">
                    <% }%>

                    <% if (!(bDnb || bMultipleSameDayGroupAppt) && !props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {%>
                    <fmt:message key="appointment.addappointment.btnRepeat" var="btnRepeatMsg"/>
                    <input type="button" id="apptRepeatButton" class="btn btn-primary"
                           value="${carlos:forHtmlAttribute(btnRepeatMsg)}"
                           onclick="onButRepeat()" <%=disabled%>>
                    <% } %>
                    <fmt:message key="global.btnBack" var="btnBackMsg"/>
                    <input type="button" id="backButton" class="btn btn-secondary"
                           value="${carlos:forHtmlAttribute(btnBackMsg)}"
                           onClick="cancelPageLock(); if (window.opener) { window.close(); } else { window.history.back(); }">

                </div>
            </div>

</form>

        <div class="row mt-3 g-3">
            <%if (bFromWL && demoNo != null && demoNo.length() > 0) {%>
            <div class="col-md-4">
                <div class="card">
                    <div class="card-header">
                        <fmt:message key="appointment.addappointment.msgDemgraphics"/>
                        <a title="Master File"
                           onclick="popup(700,1000,'<%=request.getContextPath() %>/demographic/DemographicEdit?demographic_no=<carlos:encode value='<%= demoNo %>' context="uriComponent"/>','master')"
                           href="javascript: function myFunction() {return false; }"><fmt:message key="appointment.addappointment.btnEdit"/></a>
                        &nbsp;<fmt:message key="appointment.addappointment.msgSex"/>: <carlos:encode value='<%= sex %>' context="html"/>
                        &nbsp;<fmt:message key="appointment.addappointment.msgDOB"/>: <carlos:encode value='<%= dob %>' context="html"/>
                    </div>
                    <ul class="list-group list-group-flush">
                        <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgHin"/>:</strong> <carlos:encode value='<%= hin.replace("null", "") %>' context="html"/></li>
                        <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgAddress"/>:</strong> <carlos:encode value='<%= StringUtils.trimToEmpty(address) %>' context="html"/>, <carlos:encode value='<%= StringUtils.trimToEmpty(city) %>' context="html"/>, <carlos:encode value='<%= StringUtils.trimToEmpty(province) %>' context="html"/>, <carlos:encode value='<%= StringUtils.trimToEmpty(postal) %>' context="html"/></li>
                        <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgPhone"/>:</strong> <b><fmt:message key="appointment.addappointment.msgH"/></b>: <carlos:encode value='<%= StringUtils.trimToEmpty(phone) %>' context="html"/> <b><fmt:message key="appointment.addappointment.msgW"/></b>: <carlos:encode value='<%= StringUtils.trimToEmpty(phone2) %>' context="html"/></li>
                        <li class="list-group-item"><strong><fmt:message key="appointment.addappointment.msgEmail"/>:</strong> <carlos:encode value='<%= StringUtils.trimToEmpty(email) %>' context="html"/></li>
                    </ul>
                </div>
            </div>
            <%}%>

            <%
                String formTblProp = props.getProperty("appt_formTbl", "");
                String[] formTblNames = formTblProp.split(";");
                int numForms = 0;
                List<String[]> formResults = new ArrayList<>();
                for (String formTblName : formTblNames) {
                    if ((formTblName != null) && !formTblName.equals("")) {
                        for (EncounterForm ef : encounterFormDao.findByFormTable(formTblName)) {
                            String formName = ef.getFormName();
                            boolean formComplete = false;
                            EctFormData.PatientForm[] ptForms = EctFormData.getPatientFormsFromLocalAndRemote(loggedInInfo, demoNo, formTblName);
                            if (ptForms.length > 0) {
                                formComplete = true;
                            }
                            formResults.add(new String[]{formName, formComplete ? "true" : "false"});
                            numForms++;
                        }
                    }
                }
                if (numForms > 0) {
            %>
            <div class="col-md-4">
                <div class="card">
                    <div class="card-header"><fmt:message key="appointment.addappointment.msgFormsSaved"/></div>
                    <ul class="list-group list-group-flush">
                        <% for (String[] fr : formResults) { %>
                        <li class="list-group-item"><strong><carlos:encode value='<%= fr[0] %>' context="html"/>:</strong>
                            <% if ("true".equals(fr[1])) { %>
                            <fmt:message key="appointment.addappointment.msgFormCompleted"/>
                            <% } else { %>
                            <fmt:message key="appointment.addappointment.msgFormNotCompleted"/>
                            <% } %>
                        </li>
                        <% } %>
                    </ul>
                </div>
            </div>
            <% } %>

            <div class="<%= (bFromWL && demoNo != null && demoNo.length() > 0) ? "col-md-4" : "col-md-12" %>">
                <fmt:message key="appointment.addappointment.statusNoShow" var="statusNoShow"/>
                <fmt:message key="appointment.addappointment.statusCancelled" var="statusCancelled"/>
                <div class="card">
                    <div class="card-header"><fmt:message key="appointment.addappointment.msgOverview"/></div>
                    <div class="card-body p-0">
                        <table class="table table-sm table-striped mb-0">
                            <thead>
                                <tr>
                                    <th><fmt:message key="Appointment.formDate"/></th>
                                    <th><fmt:message key="Appointment.formStartTime"/></th>
                                    <th><fmt:message key="appointment.addappointment.msgProvider"/></th>
                                    <th><fmt:message key="appointment.addappointment.msgComments"/></th>
                                </tr>
                            </thead>
                            <tbody>
                            <%
                                int iRow = 0;
                                if (bFromWL && demoNo != null && demoNo.length() > 0) {
                                    Object[] param2 = new Object[3];
                                    param2[0] = demoNo;
                                    Calendar cal2 = Calendar.getInstance();
                                    param2[1] = new java.sql.Date(cal2.getTime().getTime());
                                    java.util.Date start = cal2.getTime();
                                    cal2.add(Calendar.YEAR, 1);
                                    java.util.Date end = cal2.getTime();
                                    param2[2] = new java.sql.Date(cal2.getTime().getTime());

                                    for (Object[] result : appointmentDao.search_appt_future(Integer.parseInt(demoNo), start, end)) {
                                        Appointment a = (Appointment) result[0];
                                        p = (Provider) result[1];
                                        iRow++;
                                        if (iRow > iPageSize) break;
                            %>
                                <tr>
                                    <td><%=ConversionUtils.toDateString(a.getAppointmentDate())%></td>
                                    <td><%=ConversionUtils.toTimeString(a.getStartTime())%></td>
                                    <td><carlos:encode value='<%= p.getFormattedName() %>' context="html"/></td>
                                    <td><%=a.getStatus() == null ? "" : (a.getStatus().startsWith("N") ? pageContext.getAttribute("statusNoShow") : (a.getStatus().startsWith("C") ? pageContext.getAttribute("statusCancelled") : ""))%></td>
                                </tr>
                            <%
                                    }
                                    iRow = 0;
                                    cal2 = Calendar.getInstance();
                                    cal2.add(Calendar.YEAR, -1);

                                    for (Object[] result : appointmentDao.search_appt_past(Integer.parseInt(demoNo), start, cal2.getTime())) {
                                        Appointment a = (Appointment) result[0];
                                        p = (Provider) result[1];
                                        iRow++;
                                        if (iRow > iPageSize) break;
                            %>
                                <tr>
                                    <td><%=ConversionUtils.toDateString(a.getAppointmentDate())%></td>
                                    <td><%=ConversionUtils.toTimeString(a.getStartTime())%></td>
                                    <td><carlos:encode value='<%= p.getFormattedName() %>' context="html"/></td>
                                    <td><%=a.getStatus() == null ? "" : (a.getStatus().startsWith("N") ? pageContext.getAttribute("statusNoShow") : (a.getStatus().startsWith("C") ? pageContext.getAttribute("statusCancelled") : ""))%></td>
                                </tr>
                            <%
                                    }
                                }
                            %>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        </div>
    </div>
    </body>

</html>
