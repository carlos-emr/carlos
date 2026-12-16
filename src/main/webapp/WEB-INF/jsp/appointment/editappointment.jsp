<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
    Edits an existing appointment, including scheduling details, status, notes,
    recurring/group actions, and receipt generation.

    Request parameters include appointment_no and the appointment's editable
    demographic, provider, date, time, status, and scheduling fields. Update &
    Receipt validates the form, reserves the named receipt window during the
    user gesture, and reuses that window after the update succeeds.

    @since 2026-07-30
--%>
<!DOCTYPE html>

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@page import="io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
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

<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>
<%@page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>

<%@page import="io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl" %>
<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");

%>


<%@ page import="java.util.*" %>

<%@ page import="java.math.*" %>
<%@ page import="java.time.LocalDateTime" %>
<%@ page import="java.time.format.DateTimeFormatter" %>
<%@ page import="java.time.format.FormatStyle" %>
<%@ page import="java.time.ZoneId" %>
<%@ page import="io.github.carlos_emr.carlos.appt.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.OtherIdManager" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicCustDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.EncounterFormDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.BillingONExtDao" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProviderManager" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.LookupListManager" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.data.EctFormData" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao" %>
<%@ page import="io.github.carlos_emr.carlos.appt.ApptUtil" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict" %>
<%@ page import="io.github.carlos_emr.carlos.appt.ApptData" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationList" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationResolver" %>

<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.commn.SiteChoice" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditVersion" %>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>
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

<fmt:message key="report.appointmentReceipt.title" var="appointmentReceiptTitle"/>
<fmt:message key="appointment.editappointment.msgReceiptPending" var="appointmentReceiptPending"/>



<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags/appointment" prefix="appt" %>
<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>
<%

    String curProvider_no = request.getParameter("provider_no") != null ? request.getParameter("provider_no") : "";
    String appointment_no = request.getParameter("appointment_no") != null ? request.getParameter("appointment_no") : "";
    String curUser_no = (String) session.getAttribute("user");
    String userfirstname = (String) session.getAttribute("userfirstname");
    String userlastname = (String) session.getAttribute("userlastname");
    String deepcolor = "#CCCCFF", weakcolor = "#EEEEFF";
    String origDate = null;

    boolean appointmentTextRetry = Boolean.TRUE.equals(request.getAttribute("appointmentTextRetry"))
            || request.getAttribute("appointmentValidationErrors") != null;
    boolean bFirstDisp = true; //this is the first time to display the window
    if (request.getParameter("bFirstDisp") != null) bFirstDisp = ("true".equals(request.getParameter("bFirstDisp")));
    if (appointmentTextRetry) bFirstDisp = false;

    String mrpName = "";
    DemographicCustDao demographicCustDao = (DemographicCustDao) SpringUtils.getBean(DemographicCustDao.class);
    EncounterFormDao encounterFormDao = SpringUtils.getBean(EncounterFormDao.class);
    ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    OscarAppointmentDao appointmentDao = SpringUtils.getBean(OscarAppointmentDao.class);
    ProviderDataDao providerDao = SpringUtils.getBean(ProviderDataDao.class);
    SiteDao siteDao = SpringUtils.getBean(SiteDao.class);
    ProviderDao pDao = SpringUtils.getBean(ProviderDao.class);
    BillingONCHeader1Dao cheader1Dao = SpringUtils.getBean(BillingONCHeader1Dao.class);

    ProviderManager providerManager = SpringUtils.getBean(ProviderManager.class);
    ProgramManager programManager = SpringUtils.getBean(ProgramManager.class);
    //String demographic_nox = (String)session.getAttribute("demographic_nox");
    // The day sheet appends demographic_no, provider_no, date and time to this link, but a
    // link that carries only appointment_no (a bookmark, the receipt window, a support link)
    // does not. The appointment record is the authority for which patient it belongs to, so
    // load it up front and fall back to it rather than parsing an absent request parameter
    // and dying with NumberFormatException before the page renders (#3729). The gate action
    // has already rejected a missing, non-numeric or unknown appointment_no.
    Appointment apptFromRequest = null;
    if (!appointment_no.isEmpty()) {
        try {
            apptFromRequest = appointmentDao.find(Integer.parseInt(appointment_no));
        } catch (NumberFormatException nfe) {
            apptFromRequest = null;
        }
    }
    String demographic_nox = request.getParameter("demographic_no");
    String appointmentEditVersion = request.getParameter(AppointmentEditVersion.PARAMETER);
    if (appointmentEditVersion == null && bFirstDisp && apptFromRequest != null) {
        appointmentEditVersion = AppointmentEditVersion.of(apptFromRequest,
                OtherIdManager.getApptOtherId(appointment_no, "appt_mc_number"));
    }
    if ((demographic_nox == null || demographic_nox.isEmpty()) && apptFromRequest != null) {
        demographic_nox = String.valueOf(apptFromRequest.getDemographicNo());
    }
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Demographic demographicTmp = demographicManager.getDemographic(loggedInInfo, demographic_nox);
    String proNoTmp = demographicTmp == null ? null : demographicTmp.getProviderNo();
    if (demographicTmp != null && proNoTmp != null && proNoTmp.length() > 0) {
        Provider providerTmp = pDao.getProvider(demographicTmp.getProviderNo());
        if (providerTmp != null) {
            mrpName = providerTmp.getFormattedName();
        }
    }

    String providerNo = loggedInInfo.getLoggedInProviderNo();
    Facility facility = loggedInInfo.getCurrentFacility();

    List<Program> programs = programManager.getActiveProgramByFacility(providerNo, facility.getId());

    LookupListManager lookupListManager = SpringUtils.getBean(LookupListManager.class);
    LookupList reasonCodes = lookupListManager.findLookupListByName(loggedInInfo, "reasonCode");
    pageContext.setAttribute("reasonCodes", reasonCodes);

    ApptData apptObj = ApptUtil.getAppointmentFromSession(request);

    List<BillingONCHeader1> cheader1s = null;
    // demographic_nox is "0" for a free slot on the day sheet and absent on the add-appointment
    // flows, neither of which has billing history to fetch.
    if ("ON".equals(CarlosProperties.getInstance().getProperty("billregion", "ON"))
            && demographic_nox != null && demographic_nox.matches("\\d+")
            && !"0".equals(demographic_nox)) {
        cheader1s = cheader1Dao.getBillCheader1ByDemographicNo(Integer.parseInt(demographic_nox));
    }

    BillingONExtDao billingOnExtDao = (BillingONExtDao) SpringUtils.getBean(BillingONExtDao.class);
    CarlosProperties pros = CarlosProperties.getInstance();
    boolean statusEditable = pros.isAppointmentStatusEditingEnabled();
    String apptStatusHere = pros.getProperty("appt_status_here");

    AppointmentStatusMgr apptStatusMgr = new AppointmentStatusMgrImpl();
    List<AppointmentStatus> allStatus = apptStatusMgr.getAllActiveStatus();

    String useProgramLocation = CarlosProperties.getInstance().getProperty("useProgramLocation");
    String moduleNames = CarlosProperties.getInstance().getProperty("ModuleNames");
    boolean caisiEnabled = moduleNames != null && org.apache.commons.lang3.StringUtils.containsIgnoreCase(moduleNames, "Caisi");
    boolean locationEnabled = caisiEnabled && (useProgramLocation != null && useProgramLocation.equals("true"));

    // The Location List replaces the free-text location only while it has an active item and no
    // site setup (multisite, scheduleSiteID, CAISI programs) is configured; those keep their controls.
    AppointmentLocationList appointmentLocations = SpringUtils.getBean(AppointmentLocationResolver.class).load();
    boolean locationMode = appointmentLocations.isLocationMode();

    CaseManagementManager caseManagementManager = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);


    boolean isSiteSelected = false;
    boolean bMultisites = IsPropertiesOn.isMultisitesEnable();
    List<Site> sites = siteDao.getActiveSitesByProviderNo((String) session.getAttribute("user"));


    Appointment appt = null;
    String demono = "", chartno = "", phone = "", rosterstatus = "", rosterstatusDisplay = "", patientStatus = "", alert = "", doctorNo = "";
    String strApptDate = bFirstDisp ? "" : request.getParameter("appointment_date");

    if (bFirstDisp) {
        appt = apptFromRequest;
        pageContext.setAttribute("appointment", appt);
    }

    String statusCode = StringUtils.defaultString(request.getParameter("status"));
    String importedStatus = null;
    if (bFirstDisp) {
        statusCode = appt.getStatus();
        importedStatus = appt.getImportedStatus();
    }

    int curSelect = -1;
    String signOrVerify = "";
    if (statusEditable && statusCode != null && statusCode.length() > 1 && (statusCode.endsWith("S") || statusCode.endsWith("V"))
            && !statusCode.equals(ApptUtil.activeClipboardStatus(statusCode, allStatus))) {
        signOrVerify = statusCode.substring(statusCode.length() - 1);
        statusCode = statusCode.substring(0, statusCode.length() - 1);
    }
    if (bFirstDisp) {
        demono = String.valueOf(appt.getDemographicNo());
    } else if (request.getParameter("demographic_no") != null && !request.getParameter("demographic_no").equals("")) {
        demono = request.getParameter("demographic_no");
    }

    //get chart_no from demographic table if it exists
    if (!demono.equals("0") && !demono.equals("")) {
        Demographic d = demographicManager.getDemographic(loggedInInfo, demono);
        if (d != null) {
            chartno = d.getChartNo();
            phone = d.getPhone();
            rosterstatus = d.getRosterStatus();
            rosterstatusDisplay = d.getRosterStatusDisplay(io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));
            patientStatus = StringUtils.defaultString(d.getPatientStatus());
        }

        DemographicCust demographicCust = demono.matches("\\d+")
                ? demographicCustDao.find(Integer.parseInt(demono))
                : null;
        if (demographicCust != null) {
            alert = StringUtils.defaultString(demographicCust.getAlert());
        }

    }

    CarlosProperties props = CarlosProperties.getInstance();
    String displayStyle = "display:none";
    String myGroupNo = providerPreference.getMyGroupNo();
    boolean bMultipleSameDayGroupAppt = false;
%>

<html lang="${carlos:forHtmlAttribute(appointmentLocale.language)}">
    <head>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/dobSearchKeyword.js"></script>
        <fmt:message key="demographic.zdemographicfulltitlesearch.msgDobFormat" var="dobFormatMessage"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="appointment.editappointment.title"/></title>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <script src="${pageContext.request.contextPath}/share/javascript/codePointLengthLimits.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <script src="${pageContext.request.contextPath}/js/checkDate.js"></script>
        <script src="${pageContext.request.contextPath}/js/appointmentPatientLink.js"></script>
        <script src="${pageContext.request.contextPath}/js/appointmentTextBounds.js"></script>
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/appointmentLocationSelect.js"></script>

        <style>

    html {
        overscroll-behavior: none;
    }

    :root *:not(h2):not(h4):not(.input-group > .btn) {
        font-size: 12px;
        -webkit-font-smoothing: antialiased;
        -moz-osx-font-smoothing: grayscale;
        line-height: 1 !important;
    }

    .form-wrapper {
        display:flex;
    }

    * table tr td, * table {
        border:none !important;
    }

    .card {
       margin: 0 !important;
    }

    .card-body {
        padding: 10px !important;
    }

    .ui-selectmenu-button.ui-button {
        width: 100% !important;
    }

    .ui-button {
        padding:10px !important;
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

        <% if (bMultisites) { %>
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
        <% if (statusEditable) { %>
        <style>
            <% for (int i = 0; i < allStatus.size(); i++) {
                AppointmentStatus apptStatus = (AppointmentStatus) allStatus.get(i);
                if (java.util.Objects.equals(apptStatus.getStatus(), statusCode)) { curSelect=i;}
                String safeStatusClass = apptStatus.getStatus() != null ? apptStatus.getStatus().trim() : "";
                String safeStatusColor = SiteChoice.cssColor(apptStatus.getColor(), "");
                if (safeStatusClass.matches("[A-Za-z_][A-Za-z0-9_-]{0,63}") && !safeStatusColor.isEmpty()) {
%>
            .<%= SafeEncode.forHtmlContent(safeStatusClass) %> {
                background-color: <%= SafeEncode.forHtmlContent(safeStatusColor) %>;
            }
            <% } } %>
        </style>
        <% } %>
        <script>
            function updateTime() {
                const reTime = /^([0-1][0-9]|2[0-3]):[0-5][0-9]$/;
                const time = document.EDITAPPT.start_time.value;
                console.log("time=" + time);
                if (reTime.exec(time)) {
                    const minute = Number(time.substring(3, 5));
                    const minuteDeg = Number(time.substring(3, 5)) * 360 / 60;
                    const hourDeg = (Number(time.substring(0, 2)) % 12 + (minute / 60)) * 360 / 12;
                    console.log("minute=" + minute + " minDeg =" + minuteDeg);
                    document.getElementById("header").style.backgroundImage = `url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><circle cx='20' cy='20' r='18.5' fill='none' stroke='%23222' stroke-width='3' /><path d='M20,4 20,8 M4,20 8,20 M36,20 32,20 M20,36 20,32' stroke='%23bbb' stroke-width='1' /><circle cx='20' cy='20' r='2' fill='%23222' stroke='%23222' stroke-width='2' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,4 20.5,4 21.5,24.5 Z' fill='%23222' style='transform:rotate(` + minuteDeg + `deg); transform-origin: 50% 50%;' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,8.5 20.5,8.5 21.5,24.5 Z' style='transform:rotate(` + hourDeg + `deg); transform-origin: 50% 50%;' /></svg>")`;
                }
            }


            function toggleView() {
                showHideItem('editAppointment');
                showHideItem('viewAppointment');
            }

            function demographicdetail(vheight, vwidth) {
                if (document.forms['EDITAPPT'].demographic_no.value === "") return;
                self.close();
                var page = "<%=request.getContextPath() %>/demographic/DemographicEdit?demographic_no=" + document.forms['EDITAPPT'].demographic_no.value + "";
                //windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=600,screenY=200,top=0,left=0";
                var popup = window.open(page, "demographic")//, windowprops);
            }

            function onButRepeat() {
                if (calculateEndTime()) {
                    document.forms[0].action = "<%=request.getContextPath() %>/appointment/appointmenteditrepeatbooking";
                    CarlosAppointmentPatientLink.submitForm(document.forms[0]);
                }
            }

            var saveTemp = 0;

            function setfocus() {
                this.focus();
                document.EDITAPPT.keyword.focus();
                document.EDITAPPT.keyword.select();
            }

            function showJSAlert(msg) {
                var el = document.getElementById('jsAlertBanner');
                el.querySelector('#jsAlertText').textContent = msg;
                el.style.display = '';
            }

            function onBlockFieldFocus(obj) {
                obj.blur();
                document.EDITAPPT.keyword.focus();
                document.EDITAPPT.keyword.select();
                showJSAlert("${carlos:forJavaScript(fillNameFieldMessage)}");
            }

            function labelprint(vheight, vwidth, varpage) {
                var page = "" + varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=600,screenY=200,top=0,left=0";
                var popup = window.open(page, "encounterhist", windowprops);
            }

            function onButDelete() {
                saveTemp = 1;
            }

            function onButUpdate() {
                saveTemp = 2;
            }

            function reserveAppointmentReceiptWindow() {
                var receiptWindow = popupFocusPage(350, 750, '', 'appointmentReceipt');
                if (receiptWindow != null) {
                    var receiptDocument = receiptWindow.document;
                    receiptDocument.title = '${carlos:forJavaScript(appointmentReceiptTitle)}';
                    receiptDocument.body.textContent = '${carlos:forJavaScript(appointmentReceiptPending)}';
                }
            }

            function onButCancel() {
                var aptStat = document.EDITAPPT.status.value;
                if (aptStat.indexOf('B') === 0) {
                    var agree = confirm("<fmt:message key="appointment.editappointment.msgCanceledBilledConfirmation"/>");
                    if (!agree) {
                        return;
                    }
                }
                document.EDITAPPT.displaymode.value = 'Update Appt';
                document.EDITAPPT.buttoncancel.value = 'Cancel Appt';
                CarlosAppointmentPatientLink.submitForm(document.EDITAPPT);
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            function onSub() {
                if (saveTemp === 1) {
                    var aptStat = document.EDITAPPT.status.value;
                    if (aptStat.indexOf('B') === 0) {
                        return (confirm("<fmt:message key="appointment.editappointment.msgDeleteBilledConfirmation"/>"));
                    } else {
                        return (confirm("<fmt:message key="appointment.editappointment.msgDeleteConfirmation"/>"));
                    }
                }
                if (saveTemp === 2) {
                    if (!CarlosAppointmentTextBounds.validate(document.EDITAPPT, showJSAlert)) {
                        document.EDITAPPT.printReceipt.value = '';
                        return false;
                    }
                    if (!calculateEndTime()) {
                        document.EDITAPPT.printReceipt.value = '';
                        return false;
                    }
                    if (document.EDITAPPT.printReceipt.value === '1') {
                        reserveAppointmentReceiptWindow();
                    }
                }
                return true;
            }

            function calculateEndTime() {
                var stime = document.EDITAPPT.start_time.value;
                var vlen = stime.indexOf(':') === -1 ? 1 : 2;

                if (vlen === 1 && stime.length === 4) {
                    document.EDITAPPT.start_time.value = stime.substring(0, 2) + ":" + stime.substring(2);
                    stime = document.EDITAPPT.start_time.value;
                }

                if (stime.length != 5) {
                    showJSAlert("<fmt:message key="Appointment.msgInvalidDateFormat"/>");
                    return false;
                }

                var shour = stime.substring(0, 2);
                var smin = stime.substring(stime.length - vlen);
                var duration = document.EDITAPPT.duration.value;

                if (isNaN(duration)) {
                    showJSAlert("<fmt:message key="Appointment.msgFillTimeField"/>");
                    return false;
                }

                if (parseInt(duration, 10) === 0) {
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
                document.EDITAPPT.end_time.value = shour + ":" + smin;
                if (shour > 23) {
                    showJSAlert("<fmt:message key="Appointment.msgCheckDuration"/>");
                    return false;
                }
                return true;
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
                        if (ch === ":") {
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
                    if (colonIdx === -1) {
                        if (obj.value.length < 3) showJSAlert("<fmt:message key="Appointment.msgFillValidTimeField"/>");
                        obj.value = obj.value.substring(0, obj.value.length - 2) + ":" + obj.value.substring(obj.value.length - 2);
                    }
                }

                var hours = "";
                var minutes = "";

                colonIdx = obj.value.indexOf(':');
                if (colonIdx < 1)
                    hours = "00";
                else if (colonIdx === 1)
                    hours = "0" + obj.value.substring(0, 1);
                else
                    hours = obj.value.substring(0, 2);

                minutes = obj.value.substring(colonIdx + 1, colonIdx + 3);
                if (minutes.length === 0)
                    minutes = "00";
                else if (minutes.length === 1)
                    minutes = "0" + minutes;
                else if (minutes > 59)
                    minutes = "00";

                obj.value = hours + ":" + minutes;
            }

            <% if (apptObj!=null) { %>

            function pasteAppt(multipleSameDayGroupAppt) {

                var warnMsgId = document.getElementById("tooManySameDayGroupApptWarning");

                if (multipleSameDayGroupAppt) {
                    warnMsgId.style.display = "block";
                    if (document.EDITAPPT.updateButton) {
                        document.EDITAPPT.updateButton.style.display = "none";
                    }
                    if (document.EDITAPPT.groupButton) {
                        document.EDITAPPT.groupButton.style.display = "none";
                    }
                    if (document.EDITAPPT.deleteButton) {
                        document.EDITAPPT.deleteButton.style.display = "none";
                    }
                    if (document.EDITAPPT.cancelButton) {
                        document.EDITAPPT.cancelButton.style.display = "none";
                    }
                    if (document.EDITAPPT.noShowButton) {
                        document.EDITAPPT.noShowButton.style.display = "none";
                    }
                    if (document.EDITAPPT.labelButton) {
                        document.EDITAPPT.labelButton.style.display = "none";
                    }
                    if (document.EDITAPPT.repeatButton) {
                        document.EDITAPPT.repeatButton.style.display = "none";
                    }
                }
                //else {
                //   warnMsgId.style.display = "none";
                //}
                document.EDITAPPT.status.value = "<carlos:encode value='<%= apptObj.getStatus() %>' context="javaScriptBlock"/>";
                document.EDITAPPT.duration.value = "<carlos:encode value='<%= apptObj.getDuration() %>' context="javaScriptBlock"/>";
                document.EDITAPPT.chart_no.value = "<carlos:encode value='<%= apptObj.getChart_no() %>' context="javaScriptBlock"/>";
                document.EDITAPPT.keyword.value = "<carlos:encode value='<%= apptObj.getName() %>' context="javaScriptBlock"/>";
                document.EDITAPPT.demographic_no.value = "<carlos:encode value='<%= apptObj.getDemographic_no() %>' context="javaScriptBlock"/>";
                // The pasted name and link belong together; make them the new baseline. ApptData
                // carries no alert/status/MRP, so a different patient clears the MRP and hides
                // the previous patient's banners rather than leave them describing the wrong chart.
                CarlosAppointmentPatientLink.rebase(document.EDITAPPT.keyword);
                document.forms[0].reason.value = "<carlos:encode value='<%= apptObj.getReason() %>' context="javaScriptBlock"/>";
                document.forms[0].notes.value = "<carlos:encode value='<%= apptObj.getNotes() %>' context="javaScriptBlock"/>";
                <% if (locationMode) {
                    // As on the add page: a pasted location is selected by code or by name, and one the
                    // dropdown cannot select (an item disabled since) is offered as a legacy option.
                    AppointmentLocationList.Choice pasted = appointmentLocations.pastedChoice(apptObj.getLocationCode(), apptObj.getLocation());
                %>
                selectAppointmentLocationCode(document.EDITAPPT.locationCode, "<carlos:encode value='<%= pasted.value() %>' context="javaScriptBlock"/>");
                <% if (pasted.legacy() != null) { %>
                <%-- Raw on purpose: the label is encoded for JavaScript below and set as option text, never parsed as HTML. --%>
                <fmt:message key="appointment.location.legacyOption" var="pastedLegacyLabel"><fmt:param value="<%= pasted.legacy().trim() %>"/></fmt:message>
                offerLegacyAppointmentLocation(document.EDITAPPT.locationCode, document.EDITAPPT.location,
                    "<carlos:encode value='<%= pasted.legacy() %>' context="javaScriptBlock"/>",
                    "<carlos:encode value="${pastedLegacyLabel}" context="javaScriptBlock"/>");
                <% } %>
                <% } else { %>
                document.EDITAPPT.location.value = "<carlos:encode value='<%= apptObj.getLocation() %>' context="javaScriptBlock"/>";
                <% } %>
                document.EDITAPPT.resources.value = "<carlos:encode value='<%= apptObj.getResources() %>' context="javaScriptBlock"/>";
                document.EDITAPPT.type.value = "<carlos:encode value='<%= apptObj.getType() %>' context="javaScriptBlock"/>";
                if ('<carlos:encode value='<%= apptObj.getUrgency() %>' context="javaScriptBlock"/>' === 'critical') {
                    document.EDITAPPT.urgency.checked = "checked";
                }
            }

            <% } %>

            function onCut() {
                CarlosAppointmentPatientLink.submitForm(document.EDITAPPT);
            }


            function openTypePopup() {
                windowprops = "height=250,width=500,location=no,scrollbars=no,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=100,left=100";
                var popup = window.open("appointmentTypeAction?type=" + document.forms['EDITAPPT'].type.value, "Appointment Type", windowprops);
                if (popup != null) {
                    if (popup.opener === null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function setType(typeSel, reasonSel, locSel, durSel, notesSel, resSel) {
                document.forms['EDITAPPT'].type.value = typeSel;
                // The blank entry, and a type kept because the list no longer holds it, carry no settings:
                // choosing one changes the type only. Their missing settings were written into the notes,
                // resources and location as "undefined", and an empty duration left no end time (#6921).
                if (durSel === undefined || durSel === '') {
                    return;
                }
                document.forms['EDITAPPT'].reason.value = reasonSel;
                document.forms['EDITAPPT'].duration.value = durSel;
                document.forms['EDITAPPT'].notes.value = notesSel;
                document.forms['EDITAPPT'].resources.value = resSel;
                var loc = document.forms['EDITAPPT'].location;
                if (document.forms['EDITAPPT'].locationCode) {
                    selectAppointmentLocationByName(document.forms['EDITAPPT'].locationCode, locSel);
                } else if (loc.nodeName.toUpperCase() === 'SELECT') {
                    for (c = 0; c < loc.length; c++) {
                        if (loc.options[c].innerHTML === locSel) {
                            loc.selectedIndex = c;
                            loc.style.backgroundColor = loc.options[loc.selectedIndex].style.backgroundColor;
                            break;
                        }
                    }
                } else if (loc.nodeName.toUpperCase() === "INPUT") {
                    document.forms['EDITAPPT'].location.value = locSel;
                }
            }

            function parseSearch() {
                // sane defaults
                document.getElementById("search_mode").value = 'search_name';

                var keyObj = document.forms['EDITAPPT'].keyword;
                var keyVal = keyObj.value.trim();
                keyObj.value = keyVal;

                // start with the loosest pattern
                // address pattern 293 Meridian
                const reAddr = /^\d{1,9}[\s]\w*/;
                if (reAddr.exec(keyVal)) {
                    document.getElementById("search_mode").value = "search_address";
                }

                //Ontario hin 10 didgits  MSP 9 didgits Regie 4 alpha + 8 digits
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

            jQuery(document).ready(function () {
                var belowTbl = jQuery("#belowTbl");
                if (belowTbl != null && belowTbl.length > 0 && belowTbl.find("tr").length === 2) {
                    jQuery(belowTbl.find("tr")[1]).remove();
                }
            });
            jQuery(document).ready(function () {

                var searchDemoUrl = "<%= request.getContextPath() %>/demographic/SearchDemographic";

                // Keeps #keyword and #demographic_no/#mrp in step and refreshes the patient
                // banners on every link: commits a highlighted row on blur/submit and
                // reconciles a hand-edited name (issue #3883). See
                // js/appointmentPatientLink.js for the semantics.
                var patientLink = CarlosAppointmentPatientLink.attach(document);

                jQuery("#keyword").autocomplete({
                    source: function (req, res) {
                        jQuery.ajax({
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
                        // Script changes fire no event; the portal booking box (portalBookingPrompt.js)
                        // listens for this one to see that the patient may have changed.
                        document.getElementById('keyword').dispatchEvent(new Event('change'));
                        return false;
                    },
                    select: function (event, ui) {
                        patientLink.commit(ui.item);
                        document.getElementById('keyword').dispatchEvent(new Event('change'));
                        return false;
                    },
                    close: function (event) {
                        patientLink.menuClosed(event);
                    }
                })
                    .autocomplete("instance")._renderItem = function (ul, item) {
                    var $b = jQuery("<b>").text(item.label || "");
                    var $div = jQuery("<div>").append($b).append("<br>").append(document.createTextNode(item.provider || ""));
                    return jQuery("<li>").append($div).appendTo(ul);
                };


                jQuery.widget('custom.myselectmenu', jQuery.ui.selectmenu, {

                    /**
                     * @see {@link https://api.jqueryui.com/selectmenu/#method-_renderItem}
                     */
                    _renderItem: function (ul, item) {
                        var $div = jQuery("<div>");
                        var $header = jQuery("<b>").text(item.label || "");
                        $div.append($header);
                        var dur = item.element.attr("data-dur");
                        if (dur && dur.length > 0) {
                            $div.append(document.createTextNode("\u00a0" + dur + "\u00a0"));
                            $div.append(jQuery("<span>").html("<fmt:message key='provider.preference.min'/>"));
                        }
                        var notesVal = item.element.attr("data-notes");
                        if (notesVal && notesVal.length > 0) {
                            $div.append(jQuery("<span>").html("&nbsp;&nbsp;"));
                            var $notesIcon = jQuery("<span>").css("color", "gray").append(
                                jQuery("<i>").addClass("fa-solid fa-pencil").attr("title", "<fmt:message key="Appointment.formNotes"/>:\u00a0" + notesVal)
                            );
                            $div.append($notesIcon);
                        }
                        $div.append(jQuery("<br>"));
                        var reasonVal = item.element.attr("data-reason");
                        if (reasonVal && reasonVal.length > 0) {
                            var $reasonIcon = jQuery("<span>").css("color", "gray").append(
                                jQuery("<i>").addClass("fa-solid fa-tags").attr("title", "<fmt:message key="Appointment.formReason"/>")
                            );
                            $div.append($reasonIcon).append(jQuery("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(reasonVal));
                        }
                        var resourcesVal = item.element.attr("data-resources");
                        if (resourcesVal && resourcesVal.length > 0) {
                            $div.append(jQuery("<br>"));
                            var $resourcesIcon = jQuery("<span>").css("color", "gray").append(
                                jQuery("<i>").addClass("fa-solid fa-gear").attr("title", "<fmt:message key="Appointment.formResources"/>")
                            );
                            $div.append($resourcesIcon).append(jQuery("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(resourcesVal));
                        }
                        var locVal = item.element.attr("data-loc");
                        if (locVal && locVal.length > 1) {
                            $div.append(jQuery("<br>"));
                            var $locIcon = jQuery("<span>").css("color", "gray").append(
                                jQuery("<i>").addClass("fa-solid fa-house").attr("title", "<fmt:message key="Appointment.formLocation"/>")
                            );
                            $div.append($locIcon).append(jQuery("<span>").html("&nbsp;&nbsp;")).append(document.createTextNode(locVal));
                        }
                        return jQuery("<li>").append($div).appendTo(ul);
                    }
                });

                // render custom selectmenu
                jQuery('#type').myselectmenu({
                    change: function (event, data) {
                        label = data.item.value;
                        origReason = jQuery("textarea[name='reason']").val();
                        reason = data.item.element.attr("data-reason");
                        if (origReason.length > 0) {
                            reason = reason.concat(" -- ".concat(origReason));
                        }
                        loc = data.item.element.attr("data-loc");
                        dur = data.item.element.attr("data-dur");
                        notes = data.item.element.attr("data-notes");
                        resources = data.item.element.attr("data-resources");
                        setType(label, reason, loc, dur, notes, resources);
                    }

                });


            });

            function locale() {
                // add style for multisites location
                var loc = document.forms['EDITAPPT'].location;
                if (loc.nodeName.toUpperCase() == 'SELECT') loc.style.backgroundColor = loc.options[loc.selectedIndex].style.backgroundColor;
            }
        </script>
    </head>
    <body onload="setfocus();updateTime();locale()">
        <c:if test="${not empty appointmentValidationErrors}">
            <div class="alert alert-danger" role="alert">
                <c:forEach var="error" items="${appointmentValidationErrors}"><p>${carlos:forHtml(error)}</p></c:forEach>
                <c:if test="${appointmentReviewRequired}">
                    <c:url var="currentAppointmentUrl" value="/appointment/editappointment">
                        <c:param name="appointment_no" value="${param.appointment_no}"/>
                    </c:url>
                    <fmt:message key="appointment.edit.msgReviewCurrent" var="appointmentReviewLabel"/>
                    <a id="reviewCurrentAppointment" href="${carlos:forHtmlAttribute(currentAppointmentUrl)}" target="_blank" rel="noopener">${carlos:forHtml(appointmentReviewLabel)}</a>
                </c:if>
            </div>
        </c:if>

    <div><source:cdsSourceFields demographicNo="${not empty pageScope.appointment ? pageScope.appointment.demographicNo : param.demographic_no}" category="Appointments"/></div>

<div id="editAppointment" >
    <div class="container" >
<form name="EDITAPPT" METHOD="post" ACTION="<%=request.getContextPath() %>/appointment/UpdateRecord" onSubmit="return(onSub())"
              data-appointment-too-long="${carlos:forHtmlAttribute(appointmentTextTooLong)}"
              data-appointment-invalid="${carlos:forHtmlAttribute(appointmentTextInvalidUnicode)}"
              data-appointment-name="${carlos:forHtmlAttribute(appointmentTextName)}"
              data-appointment-reason="${carlos:forHtmlAttribute(appointmentTextReason)}"
              data-appointment-notes="${carlos:forHtmlAttribute(appointmentTextNotes)}"
              data-appointment-resources="${carlos:forHtmlAttribute(appointmentTextResources)}">
    <input type="hidden" name="appointmentEditVersion" value="<carlos:encode value='<%=StringUtils.defaultString(appointmentEditVersion)%>' context="htmlAttribute"/>">
    <input type="hidden" name="displaymode" value="">
    <input type="hidden" name="buttoncancel" value="">
    <%-- jsAlertBanner is always rendered unconditionally so showJSAlert() can always find it in the DOM --%>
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
    <%-- patientStatusBanner is always rendered so JavaScript can show/hide it when patient changes via autocomplete --%>
    <%
        String editRosterStatus = StringUtils.defaultString(rosterstatus);
        boolean editDisplayRoster = !editRosterStatus.isEmpty() && !editRosterStatus.equalsIgnoreCase("RO");
        String editRosterStatusDisplay = StringUtils.equalsIgnoreCase("NR", StringUtils.trimToEmpty(editRosterStatus))
                ? rosterstatusDisplay : editRosterStatus;
        String editPatientStatus = (patientStatus == null || patientStatus.isEmpty() || patientStatus.equalsIgnoreCase("AC")) ? "" : patientStatus;
        boolean editShowStatus = editDisplayRoster || !editPatientStatus.isEmpty();
    %>
    <fmt:message key="Appointment.msgRosterStatus" var="rosterStatusLabel"/>
    <fmt:message key="demographic.enrollementhistory.notrostered" var="rosterNotRosteredLabel"/>
    <div id="patientStatusBanner" class="alert alert-info alert-dismissible"
         data-roster-label="${carlos:forHtmlAttribute(rosterStatusLabel)}"
         data-roster-not-rostered="${carlos:forHtmlAttribute(rosterNotRosteredLabel)}"
         style="<%= editShowStatus ? "" : "display:none" %>" role="alert">
        <span id="patientStatusText"><%=editShowStatus ? SafeEncode.forHtmlContent((editPatientStatus.isEmpty() ? "" : editPatientStatus + "\u00a0") + (editDisplayRoster ? editRosterStatusDisplay : "")) : ""%></span>
        <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
    </div>
    <%-- patientAlertBanner is always rendered so JavaScript can show/hide it when patient changes via autocomplete --%>
    <div id="patientAlertBanner" class="alert alert-warning alert-dismissible"<%= (alert == null || alert.isEmpty()) ? " style=\"display:none\"" : "" %> role="alert">
        <span id="patientAlertText"><carlos:encode value='<%= alert != null ? alert : "" %>' context="html"/></span>
        <button type="button" class="btn-close" onclick="this.closest('.alert').style.display='none'" aria-label="Close"></button>
    </div>
    <div class="page-header-bar time" id="header">
        <h4 class="page-header-title">
                    <!-- We display a shortened title for the mobile version -->
                    <fmt:message key="appointment.editappointment.msgMainLabel"/>

                    <%

                        if (bFirstDisp) {

                            if (appt != null && !StringUtils.isEmpty(appt.getProviderNo())) {
                                ProviderData prov = providerDao.find(appt.getProviderNo());
                                if (prov != null) {
                                    String providerName = prov.getLastName() + ", " + prov.getFirstName();
                    %>

                    <%="".equals(providerName) ? "" : "(" + SafeEncode.forHtmlContent(providerName) + ")"%>

                    <% }
                    }
                    %>
                </h4>
            </div>
                    <%
		if (appt == null) {
%>              <div class="alert alert-danger" role="alert">
                <fmt:message key="appointment.editappointment.msgNoSuchAppointment"/>
                </div>
                    <%
			return;
		}
	} else {

%>
</h4>
    </div>


    <%
        }
    %>

    <%

        if (props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {

            if (!bFirstDisp && !demono.equals("0") && !demono.equals("")) {
                String[] sqlParam = new String[3];
                sqlParam[0] = myGroupNo; //schedule group
                sqlParam[1] = demono;
                sqlParam[2] = strApptDate;

                List<Appointment> aa = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(demono), ConversionUtils.fromDateString(strApptDate));

                // A lambda may only capture effectively final locals; apptFromRequest is reassigned above.
                final boolean retryingThisAppointment = appointmentTextRetry;
                final Appointment retriedAppointment = apptFromRequest;
                long numSameDayGroupAppts = aa.stream().filter(candidate -> !retryingThisAppointment
                        || retriedAppointment == null || !Objects.equals(candidate.getId(), retriedAppointment.getId())).count();
                bMultipleSameDayGroupAppt = (numSameDayGroupAppts > 0);
            }

            if (bMultipleSameDayGroupAppt) {
                displayStyle = "display:block";
            }
    %>
    <div id="tooManySameDayGroupApptWarning" style="<%=displayStyle%>">
        <div class="alert alert-danger alert-dismissible" role="alert">
            <h4><fmt:message key='appointment.addappointment.titleMultipleGroupDayBooking'/></h4>
            <fmt:message key='appointment.addappointment.MultipleGroupDayBooking'/>
            <button type="button" class="btn-close" onclick="document.getElementById('tooManySameDayGroupApptWarning').style.display='none'" aria-label="Close"></button>
        </div>
    </div>
    <%
        }

        // The form posts a display label as doctorNo, while search links use doctor_no.
        // The loaded patient is authoritative on both initial display and validation rerender.
        doctorNo = demographicTmp == null ? "" : StringUtils.defaultString(demographicTmp.getProviderNo());
    %>
            <div class="bg-light border rounded p-2">
        <div class="form-wrapper">
    <div class="table-responsive">
    <table class="table table-sm">
                <tr>
                    <td>
                        <label for="date"><fmt:message key="Appointment.formDate"/>:</label>
                    </td>
                    <td>
                <input type="date" class="form-control" name="appointment_date" id="date"
                               value="<carlos:encode value='<%= bFirstDisp?ConversionUtils.toDateString(appt.getAppointmentDate()):strApptDate %>' context="htmlAttribute"/>"
                        >
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formStartTime"/>:</label>
                    </td>
                    <td>
                <input type="time" name="start_time" class="form-control"
                               value="<%=bFirstDisp?ConversionUtils.toTimeStringNoSeconds(appt.getStartTime()):SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("start_time")))%>"
                               onChange="checkTimeTypeIn(this);updateTime();">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formDuration"/>:</label>
                    </td>
                    <td>
                        <%
                            int everyMin = 1;
                            StringBuilder nameSb = new StringBuilder();
                            if (bFirstDisp) {
                                Calendar startCal = Calendar.getInstance();
                                startCal.setTime(appt.getStartTime());
                                Calendar endCal = Calendar.getInstance();
                                endCal.setTime(appt.getEndTime());

                                int endtime = (endCal.get(Calendar.HOUR_OF_DAY)) * 60 + (endCal.get(Calendar.MINUTE));
                                int starttime = (startCal.get(Calendar.HOUR_OF_DAY)) * 60 + (startCal.get(Calendar.MINUTE));
                                everyMin = endtime - starttime + 1;

                                if (!demono.equals("0") && !demono.equals("") && (demographicManager != null)) {
                                    Demographic demo = demographicManager.getDemographic(loggedInInfo, demono);
                                    nameSb.append(demo.getLastName())
                                            .append(",")
                                            .append(demo.getFirstName());
                                } else {
                                    nameSb.append(appt.getName());
                                }
                            }
                        %> <input type="hidden" name="end_time"
                                  value="<%=bFirstDisp?ConversionUtils.toTimeStringNoSeconds(appt.getEndTime()):SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("end_time")))%>"
                    >

				<input type="number" name="duration" id="duration" class="form-control"
                               value="<%=request.getParameter("duration")!=null?(request.getParameter("duration").equals(" ")||request.getParameter("duration").equals("")||request.getParameter("duration").equals("null")?(""+everyMin) :SafeEncode.forHtmlAttribute(request.getParameter("duration"))):(""+everyMin)%>"<%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>
                               onblur="calculateEndTime();">
                    </td>
                </tr>
                <tr>
                    <td>
                        <%
                            String searchMode = request.getParameter("search_mode");
                            if (searchMode == null || searchMode.isEmpty()) {
                                searchMode = CarlosProperties.getInstance().getProperty("default_search_mode", "search_name");
                            }
                        %>
                        <input type="hidden" name="orderby" value="last_name, first_name">
                        <input type="hidden" name="search_mode" id="search_mode" value="<carlos:encode value='<%= searchMode %>' context="htmlAttribute"/>">
                        <input type="hidden" name="originalpage"
                               value="<%=request.getContextPath() %>/appointment/editappointment">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="5">
                        <input type="hidden" name="ptstatus" value="active">
                        <input type="submit" name="searchBtn" id="searchBtn" class="btn btn-primary" style="margin-bottom:10px;"
                               formaction="<%=request.getContextPath() %>/demographic/DemographicSearch"
                               onclick="if (!parseSearch()) return false; document.forms['EDITAPPT'].displaymode.value='Search '"
                               value="<fmt:message key="appointment.editappointment.btnSearch"/>">
                    </td>
                    <td>
                <label for="keyword" class="visually-hidden"><fmt:message key="Appointment.formName"/></label>
                <input type="text" name="keyword" data-code-point-maxlength="255" data-appointment-original="<carlos:encode value='<%= apptFromRequest == null ? "" : StringUtils.defaultString(apptFromRequest.getName()) %>' context="htmlAttribute"/>" id="keyword" class="form-control"
                               value="<carlos:encode value='<%= appointmentTextRetry ? StringUtils.defaultString(request.getParameter("keyword")) : (bFirstDisp?nameSb.toString():(request.getParameter("name") != null ? request.getParameter("name") : "")) %>' context="htmlAttribute"/>"
                               placeholder="<fmt:message key="Appointment.formName"/>">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="reason"><fmt:message key="Appointment.formReason"/>:</label>
                    </td>
                    <td>
				<label for="reasonCode" class="visually-hidden"><fmt:message key="Appointment.formReason"/></label>
                <select name="reasonCode" id="reasonCode" class="form-select">
                            <%
                                String rCode = bFirstDisp && appt.getReasonCode() != null ? appt.getReasonCode().toString() : request.getParameter("reasonCode");
                                pageContext.setAttribute("rCode", rCode);

                            %>
                            <c:choose>
                                <c:when test="${ not empty reasonCodes  }">
                                    <c:forEach items="${ reasonCodes.items }" var="reason">
                                        <c:if test="${ reason.active }">
                                            <option value="${ reason.id }"
                                                    id="${ reason.value }" ${ rCode eq reason.id ? 'selected="selected"' : '' } >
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
                    </td>
                </tr>
                <tr>
            <td></td><td>
				<label for="reason" class="visually-hidden"><fmt:message key="Appointment.formReason"/></label>
				<textarea id="reason" class="form-control" name="reason" data-appointment-original="<carlos:encode value='<%= apptFromRequest == null ? "" : StringUtils.defaultString(apptFromRequest.getReason()) %>' context="htmlAttribute"/>" maxlength="80" rows="2" style="resize:none;"><carlos:encode value='<%= StringUtils.defaultString(bFirstDisp?appt.getReason():request.getParameter("reason")) %>' context="html"/></textarea>

                    </td>
                </tr>
                <tr>
                    <td>
                        <%-- Only one of the location controls below is rendered. Each has its own id and
                             hidden label so the ids stay unique in this source too; the caption is shared. --%>
                        <span><fmt:message key="Appointment.formLocation"/>:</span>
                    </td>
                    <td>
                        <%


                            boolean bMoreAddr = bMultisites ? true : props.getProperty("scheduleSiteID", "").equals("") ? false : true;

                            String loc = bFirstDisp ? (appt.getLocation()) : request.getParameter("location");
                            String colo = bMultisites
                                    ? ApptUtil.getColorFromLocation(sites, loc)
                                    : bMoreAddr ? ApptUtil.getColorFromLocation(props.getProperty("scheduleSiteID", ""), props.getProperty("scheduleSiteColor", ""), loc) : "white";

                            if (bMultisites) { %>
				        <label for="location" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
				        <select name="location" id="location" class="form-select" style="background-color: <%=colo%>" onchange='this.style.backgroundColor=this.options[this.selectedIndex].style.backgroundColor'>
                            <%
                                StringBuilder sb = new StringBuilder();
                                for (Site s : sites) {
                                    if (s.getName().equals(loc)) isSiteSelected = true;
                                    sb.append("<option value=\"").append(SafeEncode.forHtmlAttribute(s.getName())).append("\" class=\"").append(SafeEncode.forHtmlAttribute(s.getShortName())).append("\" style=\"background-color: ").append(SafeEncode.forCssString(s.getBgColor())).append("\" ").append(s.getName().equals(loc) ? "selected" : "").append(">").append(SafeEncode.forHtml(s.getName())).append("</option>");
                                }
                                if (isSiteSelected) {
                                    out.println(sb.toString());
                                } else {
                                    out.println("<option value='" + SafeEncode.forHtmlAttribute(loc) + "'>" + SafeEncode.forHtml(loc) + "</option>");
                                }
                            %>

                        </select>
                        <% } else {
                            isSiteSelected = true;
                            if (locationEnabled) {
                        %>
		<label for="locationProgram" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
		<select name="location" id="locationProgram" class="form-select">
                            <%
                                String location = StringUtils.defaultString(bFirstDisp ? appt.getLocation() : request.getParameter("location"));
                                if (programs != null && !programs.isEmpty()) {
                                    for (Program program : programs) {
                                        String description = StringUtils.isBlank(program.getLocation()) ? program.getName() : program.getLocation();
                            %>
                            <option value="<%=program.getId()%>" <%=(program.getId().toString().equals(location) ? "selected='selected'" : "") %>><carlos:encode value='<%= description %>' context="html"/>
                            </option>

                            <% }
                            } else { %>
                            <%-- An empty select posts no location. Retain the saved value so an
                                 empty program setup cannot make Copy/Cut omit or clear it. --%>
                            <option value="<carlos:encode value='<%= location %>' context="htmlAttribute"/>" selected><% if (location.isEmpty()) { %><fmt:message key="appointment.location.notSpecified"/><% } else { %><carlos:encode value='<%= location %>'/><% } %></option>
                            <% } %>
                        </select>
                        <% } else if (locationMode) {
                            // First display starts from the saved booking; a re-render (patient search,
                            // refused save) keeps what the form posted, with its legacy text still offered.
                            AppointmentLocationList.Choice locationChoice = bFirstDisp
                                    ? appointmentLocations.choiceFor(appt.getLocationCode(), appt.getLocation())
                                    : AppointmentLocationList.Choice.posted(request.getParameter("locationCode"), request.getParameter("location"));
                        %>
		<label for="locationCode" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
		<appt:locationSelect choices="<%= appointmentLocations.getChoices(locationChoice.code()) %>"
		                     selected="<%= locationChoice.value() %>" legacy="<%= locationChoice.legacy() %>"
		                     selectId="locationCode" cssClass="form-select"/>
                        <% } else { %>
		        <label for="locationText" class="visually-hidden"><fmt:message key="Appointment.formLocation"/></label>
		        <input type="text" class="form-control" name="location" id="locationText"
                       value="<carlos:encode value='<%= bFirstDisp?appt.getLocation():(request.getParameter("location") != null ? request.getParameter("location") : "") %>' context="htmlAttribute"/>" >
                        <% } %>
                        <% } %>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="user_id"><fmt:message key="Appointment.formCreator"/>:</label>
                    </td>
                    <td>
                        <% String lastCreatorNo = bFirstDisp ? (appt.getCreator()) : request.getParameter("user_id"); %>
                <input type="text" class="form-control" name="user_id" id="user_id" value="<carlos:encode value='<%= lastCreatorNo %>' context="htmlAttribute"/>" readonly >
                    </td>
                </tr>
                <%
                    origDate = bFirstDisp ? ConversionUtils.toTimestampString(appt.getCreateDateTime()) : request.getParameter("createDate");
                    String lastDateTime = bFirstDisp ? ConversionUtils.toTimestampString(appt.getUpdateDateTime()) : request.getParameter("updatedatetime");
                    if (StringUtils.isBlank(lastDateTime)) {
                        lastDateTime = bFirstDisp ? ConversionUtils.toTimestampString(appt.getCreateDateTime()) : request.getParameter("createdatetime");
                    }

                    GregorianCalendar now = new GregorianCalendar();
                    String strDateTime = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DAY_OF_MONTH) + " "
                            + now.get(Calendar.HOUR_OF_DAY) + ":" + now.get(Calendar.MINUTE) + ":" + now.get(Calendar.SECOND);

                    String remarks = "";
                    if (bFirstDisp && appt.getRemarks() != null) {
                        remarks = appt.getRemarks();
                    }
                    // Convert String to Java LocalDateTime
                    DateTimeFormatter pattern1 = DateTimeFormatter.ofPattern("yyyy-M-d H:m:s");
                    LocalDateTime origDT = StringUtils.isBlank(origDate) ? null : LocalDateTime.parse(origDate, pattern1);
                    LocalDateTime lastDT = StringUtils.isBlank(lastDateTime) ? null : LocalDateTime.parse(lastDateTime, pattern1);
                    //LocalDateTime strDT = LocalDateTime.parse(strDateTime,pattern1);
                    // Get localized pattern for UI
                    DateTimeFormatter pattern2 = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(request.getLocale()).withZone(ZoneId.systemDefault());
                    String dateString1 = origDT == null ? "" : pattern2.format(origDT);
                    String dateString2 = lastDT == null ? "" : pattern2.format(lastDT);
                    //String dateString3 = pattern2.format(strDT); watch for non padded seconds etc

                %>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.CreateDate"/>:</label>
                    </td>
                    <td>
                <div class="card">
                    <div class="card-body">
                        <input type="hidden" class="form-control" name="createDate" value="<carlos:encode value='<%= origDate %>' context="htmlAttribute"/>">
                        <carlos:encode value='<%= dateString1 %>' context="html"/>
                    </div>
                </div>
                    </td>
                </tr>
                <% if (pros.isPropertyActive("mc_number")) {
                    String mcNumber = OtherIdManager.getApptOtherId(appointment_no, "appt_mc_number"); %>
                <tr>
                    <td>
                        <label for="appt_mc_number"><fmt:message key="Appointment.formMC"/>:</label>
                    </td>
                    <td>
                <input type="text" class="form-control" name="appt_mc_number" id="appt_mc_number" value="<%=bFirstDisp?mcNumber:SafeEncode.forHtmlAttribute(request.getParameter("appt_mc_number") != null ? request.getParameter("appt_mc_number") : "")%>" />
                    </td>
                </tr>
                <% } %>

            </table>
    </div>

    <div class="table-responsive">
    <table class="table table-sm">
                <tr>
                    <td>
                        <label id="apptStatusLabel" for="apptStatusSelect"><fmt:message key="Appointment.formStatus"/>:</label>
                    </td>
                    <td>
                        <%

                            if (statusEditable) { %>

                <%-- curSelect stays -1 when the appointment's status was deactivated in the status
                     editor (allStatus holds active rows only). Keep that status as the selected
                     first option so saving the form does not silently change it. --%>
                <select name="status" id="apptStatusSelect" class="form-select" style="background-color:<carlos:encode value='<%= curSelect >= 0 ? ((AppointmentStatus)allStatus.get(curSelect)).getColor() : "" %>' context="cssString"/>" onchange='this.style.backgroundColor=this.options[this.selectedIndex].style.backgroundColor' >
                            <% if (curSelect < 0 && statusCode != null && !statusCode.isEmpty()) { %>
                            <option value="<carlos:encode value='<%= statusCode + signOrVerify %>' context="htmlAttribute"/>" SELECTED><carlos:encode value='<%= statusCode + signOrVerify %>' context="html"/></option>
                            <% } %>
                            <% for (int i = 0; i < allStatus.size(); i++) { %>
                            <option class="<carlos:encode value='<%= ((AppointmentStatus)allStatus.get(i)).getStatus() %>' context="htmlAttribute"/>"
                                    style="background-color:<carlos:encode value='<%= ((AppointmentStatus)allStatus.get(i)).getColor() %>' context="cssString"/>"
                                    value="<carlos:encode value='<%= ((AppointmentStatus)allStatus.get(i)).getStatus()+signOrVerify %>' context="htmlAttribute"/>"
                                    <%=((AppointmentStatus) allStatus.get(i)).getStatus().equals(statusCode) ? "SELECTED" : ""%>><carlos:encode value='<%= ((AppointmentStatus) allStatus.get(i)).getDescription() %>' context="html"/>
                            </option>
                            <% } %>
                        </select> <%
                    } else {
                        if (importedStatus == null || importedStatus.trim().equals("")) { %>
              	<input type="text" class="form-control" name="status" aria-labelledby="apptStatusLabel" value="<carlos:encode value='<%= statusCode %>' context="htmlAttribute"/>" > <%
                    } else { %>
                <input type="text" class="form-control" name="status" aria-labelledby="apptStatusLabel" value="<carlos:encode value='<%= statusCode %>' context="htmlAttribute"/>" >
                <input type="text"  class="form-control" TITLE="Imported Status" value="<carlos:encode value='<%= importedStatus %>' context="htmlAttribute"/>" readonly> <%
                            }
                        }
                    %>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formType"/>:</label>
                    </td>
                    <td>
                        <select name="type" class="form-select" id="type"
                                title="<fmt:message key="billing.billingCorrection.msgSelectVisitType"/>">
                        <option data-dur="" data-reason=""></option><!-- important leave a blank top entry  -->

        <% AppointmentTypeDao appDao = SpringUtils.getBean(AppointmentTypeDao.class);
                                List<AppointmentType> types = appDao.listAll();
                                String currentType = StringUtils.defaultString((bFirstDisp && appt != null) ? appt.getType() : StringUtils.trimToEmpty(request.getParameter("type")));
                                boolean currentTypeListed = currentType.isEmpty();
                                for (AppointmentType type : types) {
                                    currentTypeListed |= currentType.equalsIgnoreCase(type.getName());
                                }
                                if (!currentTypeListed) {
                                    // A type since removed or renamed in the type list, or typed as free text in
                                    // OSCAR 19: offered as it is stored, selected, so a save keeps it (#6921). Like
                                    // the blank entry it carries empty settings, which the Type menu reads.
                            %>
                    <option selected data-dur="" data-reason="" value="<carlos:encode value='<%= currentType %>' context="htmlAttribute"/>"><carlos:encode value='<%= currentType %>' context="html"/></option>
                            <%
                                }
                for(AppointmentType type : types) {
                            %>
                    <option data-dur="<%= type.getDuration() %>"
                            data-reason="<carlos:encode value='<%= type.getReason() %>' context="htmlAttribute"/>"
                            data-loc="<carlos:encode value='<%= type.getLocation() %>' context="htmlAttribute"/>"
                            data-notes="<carlos:encode value='<%= type.getNotes() %>' context="htmlAttribute"/>"
                            data-resources="<carlos:encode value='<%= type.getResources() %>' context="htmlAttribute"/>"
                            <%= currentType.equalsIgnoreCase(type.getName()) ? "selected" : ""%>>
                        <carlos:encode value='<%= type.getName() %>' context="html"/>
                            </option>
                            <% } %>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formDoctor"/>:</label>
                    </td>
                    <td>
                <input type="text" readonly name="doctorNo" id="mrp" class="form-control"
                               value="<carlos:encode value='<%= providerBean.getProperty(doctorNo,"") %>' context="htmlAttribute"/>">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><a href="#" onclick="demographicdetail(550,700)" class="btn btn-link"
                                  style="padding-left:0px;">
                            <fmt:message key="global.master"/></a></label>
                    </td>
                    <td>
                <input type="text" name="demographic_no" id="demographic_no" class="form-control"
                               ONFOCUS="onBlockFieldFocus(this)" readonly
                               value="<%=bFirstDisp?( (appt.getDemographicNo())==0?"":(""+appt.getDemographicNo()) ):SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("demographic_no")))%>">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formChartNo"/>:</label>
                    </td>
                    <td>
                <input type="text" name="chart_no" class="form-control"
                    readonly value="<carlos:encode value='<%= bFirstDisp?StringUtils.trimToEmpty(chartno):io.github.carlos_emr.carlos.util.StringUtils.noNull(request.getParameter("chart_no")) %>' context="htmlAttribute"/>"
                        >
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="notes"><fmt:message key="Appointment.formNotes"/>:</label>
                    </td>
                    <td>
				<textarea id="notes" name="notes" data-appointment-original="<carlos:encode value='<%= apptFromRequest == null ? "" : StringUtils.defaultString(apptFromRequest.getNotes()) %>' context="htmlAttribute"/>" class="form-control" maxlength="65536" data-max-codepoints="32768" rows="2" style="resize:none;"><carlos:encode value='<%= StringUtils.defaultString(bFirstDisp?appt.getNotes():request.getParameter("notes")) %>' context="html"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="resources"><fmt:message key="Appointment.formResources"/>:</label>
                    </td>
                    <td>
                <input type="text" id="resources" name="resources" data-code-point-maxlength="255" data-appointment-original="<carlos:encode value='<%= apptFromRequest == null ? "" : StringUtils.defaultString(apptFromRequest.getResources()) %>' context="htmlAttribute"/>" class="form-control"
                               value="<carlos:encode value='<%= bFirstDisp?appt.getResources():(request.getParameter("resources") != null ? request.getParameter("resources") : "") %>' context="htmlAttribute"/>">
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formLastCreator"/>:</label>
                    </td>
                    <td>
                        <% lastCreatorNo = request.getParameter("user_id");
                            if (bFirstDisp) {
                                if (appt.getLastUpdateUser() != null) {
                                    ProviderData provider = providerDao.findByProviderNo(appt.getLastUpdateUser());
                                    if (provider != null) {
                                        lastCreatorNo = provider.getLastName() + ", " + provider.getFirstName();
                                    }
                                } else {
                                    lastCreatorNo = appt.getCreator();
                                }
                            }
                        %>
                <input type="text" readonly class="form-control" value="<carlos:encode value='<%= lastCreatorNo %>' context="htmlAttribute"/>" >
                    </td>
                </tr>
                <tr>
                    <td>
                        <label><fmt:message key="Appointment.formLastTime"/>:</label>
                    </td>
                    <td>
                <div class="card">
                    <div class="card-body">
                        <input type="hidden" name="lastcreatedatetime"
                               value="<carlos:encode value='<%= bFirstDisp?lastDateTime:(request.getParameter("lastcreatedatetime") != null ? request.getParameter("lastcreatedatetime") : "") %>' context="htmlAttribute"/>"
                        > <carlos:encode value='<%= dateString2 %>' context="html"/>
                        <input type="hidden" name="createdatetime" value="<%=strDateTime%>">
                        <input type="hidden" name="provider_no" value="<carlos:encode value='<%= curProvider_no %>' context="htmlAttribute"/>">
                        <input type="hidden" name="dboperation" value="">
                        <input type="hidden" name="creator"
                               value="<carlos:encode value='<%= userlastname+", "+userfirstname %>' context="htmlAttribute"/>">
                        <input type="hidden" name="remarks" value="<carlos:encode value='<%= remarks %>' context="htmlAttribute"/>">
                        <input type="hidden" name="appointment_no" value="<carlos:encode value='<%= appointment_no %>' context="htmlAttribute"/>">
                        <%-- The version of the appointment this form was rendered from. Every write route the form
                             posts to compares it with the locked row and refuses a form another user's change has
                             overtaken (AppointmentEditConflict). A redisplay (patient search, a text-length retry)
                             shows the posted fields again, so it must keep the version those fields came from. --%>
                        <input type="hidden" name="<%= AppointmentEditConflict.PARAMETER %>"
                               value="<carlos:encode value='<%= bFirstDisp ? appt.getEditVersion() : StringUtils.defaultString(request.getParameter(AppointmentEditConflict.PARAMETER)) %>' context="htmlAttribute"/>">
                    </div>
                </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <label for="urgency"><fmt:message key="Appointment.formCritical"/> <i
                                class="fa-solid fa-triangle-exclamation"></i>:</label>
                    </td>
                    <td>
                        <%
                            String urgencyChecked = new String();
                            if (bFirstDisp) {
                                if (appt.getUrgency() != null && appt.getUrgency().equals("critical")) {
                                    urgencyChecked = " checked=\"checked\" ";
                                }
                            } else {
                                if (request.getParameter("urgency") != null) {
                                    if (request.getParameter("urgency").equals("critical")) {
                                        urgencyChecked = " checked=\"checked\" ";
                                    }
                                }
                            }
                        %>
            	<input type="checkbox" class="form-check-input" name="urgency" id="urgency" value="critical" <%=urgencyChecked%> >
                    </td>
                </tr>
                <%-- #5887: the same switch as the reminder job (yes, true or on). --%>
                <% if (pros.isPropertyActive("emailApptReminder")) { %>
                <%-- #5887: the box shows the stored choice, or the posted one when a draft is shown again.
                     emailPtShown tells the action the box was on this form, so a form without it never
                     withdraws a reminder. --%>
                <% boolean emailReminderTicked = io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isOnForm(request)
                        ? io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isTicked(request)
                        : apptFromRequest != null
                          && io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isRequested(apptFromRequest.getId()); %>
                <tr>
                    <td>
                        <label for="emailPt"><fmt:message key="Appointment.formEmailReminder"/>:</label>
                    </td>
                    <td>
                <input type="checkbox" class="form-check-input" name="emailPt" id="emailPt" value="email reminder" <% if (emailReminderTicked) { %>checked<% } %>>
                <input type="hidden" name="emailPtShown" value="1">
                <%-- #5887: what happened to the reminder for this start, or when it will go. --%>
                <% io.github.carlos_emr.carlos.appointment.reminder.ReminderStatusLine emailReminderStatus = apptFromRequest == null ? null
                        : io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.statusLine(loggedInInfo,
                                apptFromRequest, (java.util.Locale) pageContext.getAttribute("appointmentLocale"));
                    if (emailReminderStatus != null) {
                        pageContext.setAttribute("emailReminderStatusKey", emailReminderStatus.messageKey());
                        pageContext.setAttribute("emailReminderStatusArgument", emailReminderStatus.argument()); %>
                <fmt:message key="${emailReminderStatusKey}" var="emailReminderStatusText"><fmt:param value="${emailReminderStatusArgument}"/></fmt:message>
                <div class="form-text" id="emailReminderStatus"><carlos:encode value="${emailReminderStatusText}"/></div>
                <% } %>
                    </td>
                </tr>
                <% } else { %>
                <tr>
                    <td></td>
                    <td></td>
                </tr>
                <% }%>
                <%-- #884: the Text Reminder box, as the email one above: the stored choice or the posted one,
                     smsPtShown so a form without the box never withdraws a text reminder, and its own status
                     line, shown to whoever may open this patient's appointment (_appointment w for the patient,
                     with the patient's record locks), as the email line is. --%>
                <% if (pros.isPropertyActive(io.github.carlos_emr.carlos.appointment.reminder.SmsReminderChannel.ENABLED_PROPERTY)) { %>
                <% boolean smsReminderTicked = io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isOnForm(request,
                                io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel.SMS)
                        ? io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isTicked(request,
                                io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel.SMS)
                        : apptFromRequest != null
                          && io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.isRequested(apptFromRequest.getId(),
                                io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel.SMS); %>
                <tr>
                    <td>
                        <label for="smsPt"><fmt:message key="Appointment.formTextReminder"/>:</label>
                    </td>
                    <td>
                <input type="checkbox" class="form-check-input" name="smsPt" id="smsPt" value="text reminder" <% if (smsReminderTicked) { %>checked<% } %>>
                <input type="hidden" name="smsPtShown" value="1">
                <% io.github.carlos_emr.carlos.appointment.reminder.ReminderStatusLine smsReminderStatus = apptFromRequest == null ? null
                        : io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice.statusLine(loggedInInfo,
                                apptFromRequest, io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel.SMS,
                                (java.util.Locale) pageContext.getAttribute("appointmentLocale"));
                    if (smsReminderStatus != null) {
                        pageContext.setAttribute("smsReminderStatusKey", smsReminderStatus.messageKey());
                        pageContext.setAttribute("smsReminderStatusArgument", smsReminderStatus.argument()); %>
                <fmt:message key="${smsReminderStatusKey}" var="smsReminderStatusText"><fmt:param value="${smsReminderStatusArgument}"/></fmt:message>
                <div class="form-text" id="smsReminderStatus"><carlos:encode value="${smsReminderStatusText}"/></div>
                <% } %>
                    </td>
                </tr>
                <% } %>
            </table>
    </div>
        </div>
        <% if (isSiteSelected) { %>
        <table class="buttonBar deep">
            <tr>
                <% if (!bMultipleSameDayGroupAppt) { %>
                <td style="text-align: left;"><input type="submit" class="btn btn-primary" id="updateButton"
                                                     formaction="<%=request.getContextPath() %>/appointment/UpdateRecord"
                                                     onclick="document.forms['EDITAPPT'].displaymode.value='Update Appt'; onButUpdate();"
                                                     value="<fmt:message key="appointment.editappointment.btnUpdateAppointment"/>">
                    <% if (!props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {%>
                    <input type="submit" id="groupButton" class="btn btn-secondary"
                           formaction="<%=request.getContextPath() %>/appointment/appointmentgrouprecords"
                           onclick="document.forms['EDITAPPT'].displaymode.value='Group Action'; onButUpdate();"
                           value="<fmt:message key="appointment.editappointment.btnGroupAction"/>">
                    <% }%>
                    <input type="submit" id="printReceiptButton" class="btn btn-secondary"
                           formaction="<%=request.getContextPath() %>/appointment/UpdateRecord"
                           onclick="document.forms['EDITAPPT'].displaymode.value='Update Appt';document.forms['EDITAPPT'].printReceipt.value='1';onButUpdate();"
                           value="<fmt:message key='appointment.editappointment.btnPrintReceipt'/>">
                    <input type="hidden" name="printReceipt" value="">
                    <input type="submit" class="btn btn-danger" id="deleteButton"
                           formaction="<%=request.getContextPath() %>/appointment/DeleteRecord"
                           onclick="document.forms['EDITAPPT'].displaymode.value='Delete Appt'; onButDelete();"
                           value="<fmt:message key="appointment.editappointment.btnDeleteAppointment"/>">
                    <input type="button" id="cancelButton" class="btn btn-dark"
                           value="<fmt:message key="appointment.editappointment.btnCancelAppointment"/>"
                           onClick="onButCancel();">
                    <input type="button"
                           name="noShowButton" id="noShowButton" class="btn btn-secondary"
                           value="<fmt:message key="appointment.editappointment.btnNoShow"/>"
                           onClick="document.EDITAPPT.action='<%=request.getContextPath() %>/appointment/UpdateRecord';document.EDITAPPT.displaymode.value='Update Appt';document.EDITAPPT.buttoncancel.value='No Show';CarlosAppointmentPatientLink.submitForm(document.EDITAPPT);">
                    <br>
                    <a class="btn"
                       onClick="window.location='<%=request.getContextPath() %>/appointment/appointmentviewrecordcard?appointment_no=' + encodeURIComponent(document.forms['EDITAPPT'].appointment_no.value)">
                        <i class="fa-solid fa-print"></i>&nbsp;<fmt:message key="appointment.editappointment.btnPrintCard"/></a>
                    <a class="btn"
                       onClick="window.open('<%=request.getContextPath() %>/demographic/ViewDemographicLabelPrintSetting?demographic_no=' + encodeURIComponent(document.EDITAPPT.demographic_no.value), 'labelprint','height=850,width=1000,resizable=yes,location=no,scrollbars=yes,menubars=no,toolbars=no')">
                        <i class="fa-solid fa-print"></i>&nbsp;<fmt:message key="appointment.editappointment.btnLabelPrint"/></a>
                    <a class="btn"
                       onclick="localStorage.setItem('copyPaste','0');document.forms['EDITAPPT'].action='<%=request.getContextPath() %>/appointment/CutRecord';document.forms['EDITAPPT'].displaymode.value='Cut';CarlosAppointmentPatientLink.submitForm(document.forms['EDITAPPT']);">
                        <i class="fa-solid fa-scissors"></i>&nbsp;<fmt:message key="appointment.appointmentedit.cut"/></a>
                    <a class="btn"
                       onclick="localStorage.setItem('copyPaste','0');document.forms['EDITAPPT'].action='<%=request.getContextPath() %>/appointment/appointmentcopyrecord';document.forms['EDITAPPT'].displaymode.value='Copy';CarlosAppointmentPatientLink.submitForm(document.forms['EDITAPPT']);">
                        <i class="fa-solid fa-copy"></i>&nbsp;<fmt:message key="appointment.appointmentedit.copy"/> </a>
                    <% if (!props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {%>
                    <input type="button" id="repeatButton" class="btn"
                           value="<fmt:message key="appointment.addappointment.btnRepeat"/>"
                           onclick="onButRepeat()">
                    <% }%>
                    <input type="button" name="Button" class="btn btn-link" value="<fmt:message key="global.btnExit"/>"
                           onClick="self.close()"></td>
                <% }%>

            </tr>
        </table>
        <% } %>


    </div>

    <div id="bottomInfo">
        <table style="width:95%;">
            <tr>
                <td style="padding-left:10px;"><label><fmt:message key="Appointment.msgTelephone"/>:</label> <carlos:encode value='<%= StringUtils.trimToEmpty(phone) %>' context="html"/>
                    <br>
                    <span><fmt:message key="Appointment.msgRosterStatus"/>:</span> <carlos:encode value='<%= StringUtils.trimToEmpty(StringUtils.equalsIgnoreCase("NR", StringUtils.trimToEmpty(rosterstatus)) ? rosterstatusDisplay : rosterstatus) %>' context="html"/>
                </td>
            </tr>
        </table>

        <% if (isSiteSelected) { %>
        <table style="width:95%; padding:3px;" id="belowTbl">
            <tr>
                <td colspan="4">
                    <%
                        if (bFirstDisp && apptObj != null) {

                            long numSameDayGroupApptsPaste = 0;

                            if (props.getProperty("allowMultipleSameDayGroupAppt", "").equalsIgnoreCase("no")) {

                                List<Appointment> aa = appointmentDao.search_group_day_appt(myGroupNo, Integer.parseInt(demono), appt.getAppointmentDate());

                                numSameDayGroupApptsPaste = aa.size() > 0 ? new Long(aa.size()) : 0;
                            }
                    %><a href=#
                         onclick="pasteAppt(<%=(numSameDayGroupApptsPaste > 0)%>);">Paste</a>
                    <% } %>
                </td>
            </tr>
            <%if (cheader1s != null && cheader1s.size() > 0) {%>
            <tr>
                <th style="color:red;">Outstanding 3rd Invoices</th>
                <th style="color:red;">Invoice Date</th>
                <th style="color:red;">Amount</th>
                <th style="color:red;">Balance</th>
            </tr>
            <%
                java.text.SimpleDateFormat fm = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                for (int i = 0; i < cheader1s.size(); i++) {
                    String payProgram = cheader1s.get(i).getPayProgram();
                    if (payProgram != null && payProgram.matches(BillingOnConstants.BILLINGMATCHSTRING_3RDPARTY)) {
                        // The header's paid (payments less refunds) is current on OSCAR 19 invoices too,
                        // whose correction-page payments never updated the invoice's payment row.
                        BigDecimal payment = cheader1s.get(i).getPaid() == null ? BigDecimal.ZERO : cheader1s.get(i).getPaid();
                        BigDecimal discount = billingOnExtDao.getAccountVal(cheader1s.get(i).getId(), billingOnExtDao.KEY_DISCOUNT);
                        BigDecimal credit = billingOnExtDao.getAccountVal(cheader1s.get(i).getId(), billingOnExtDao.KEY_CREDIT);
                        BigDecimal total = cheader1s.get(i).getTotal();
                        BigDecimal balance = total.subtract(payment).subtract(discount).add(credit);

                        if (balance.compareTo(BigDecimal.ZERO) != 0) { %>
            <tr>
                <td style="text-align: center; color:red;"><a href="javascript:void(0)"
                                                              onclick="popupPage(600,800, '<%=request.getContextPath() %>/billing/CA/ON/BillingONCorrection?billing_no=<%=cheader1s.get(i).getId()%>')">Inv
                    #<%=cheader1s.get(i).getId() %>
                </a></td>
                <td style="text-align: center; color:red;"><%=fm.format(cheader1s.get(i).getTimestamp()) %>
                </td>
                <td style="text-align: center; color:red;">$<%=cheader1s.get(i).getTotal() %>
                </td>
                <td style="text-align: center; color:red;">$<%=balance %>
                </td>
            </tr>
            <%
                            }
                        }
                    }
                }
            %>
        </table>
        <% } %>


    </div>


    <%
        String formTblProp = props.getProperty("appt_formTbl");
        String[] formTblNames = formTblProp.split(";");

        int numForms = 0;
        for (String formTblName : formTblNames) {
            if ((formTblName != null) && !formTblName.equals("")) {
                //form table name defined
                for (EncounterForm ef : encounterFormDao.findByFormTable(formTblName)) {
                    String formName = ef.getFormName();
                    pageContext.setAttribute("formName", formName);
                    boolean formComplete = false;
                    EctFormData.PatientForm[] ptForms = EctFormData.getPatientFormsFromLocalAndRemote(loggedInInfo, demono, formTblName);

                    if (ptForms.length > 0) {
                        formComplete = true;
                    }
                    numForms++;
                    if (numForms == 1) {

    %>
    <table style="background-color: #e8e8e8; margin-left:auto; vertical-align: top; padding:3px">
        <tr style="background-color:#f3f6f9">
            <th colspan="2">
                <fmt:message key="appointment.addappointment.msgFormsSaved"/>
            </th>
        </tr>
        <% } %>

        <tr style="background-color:#c0c0c0; text-align:left">
            <th style="padding-right: 20px">${carlos:forHtml(formName)}:</th>
            <% if (formComplete) { %>
            <td><fmt:message key="appointment.addappointment.msgFormCompleted"/></td>
            <% } else { %>
            <td><fmt:message key="appointment.addappointment.msgFormNotCompleted"/></td>
            <% } %>
        </tr>
        <%
                    }
                }
            }

            if (numForms > 0) { %>
    </table>
    <% } %>

</div> <!-- end of edit appointment screen -->
</form>
<% if (apptFromRequest != null && apptFromRequest.getDemographicNo() > 0) { %>
<jsp:include page="/WEB-INF/jsp/demographic/portalBookingPrompt.jsp">
    <jsp:param name="portalBookingPatient" value="<%= apptFromRequest.getDemographicNo() %>"/>
    <jsp:param name="portalBookingPatientInput" value="#demographic_no"/>
</jsp:include>
<% } %>
    </body>

</html>
