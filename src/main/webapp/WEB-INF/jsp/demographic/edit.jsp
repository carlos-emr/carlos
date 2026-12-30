<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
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
<%-- Modifications by CARLOS Contributors, 2026. --%>
<%--
    edit.jsp - Patient Demographic Edit Form (Master Page)

    Served by DemographicEdit2Action which loads all data into request attributes.
    This page includes 3 data-sharing fragments via <jsp:include> to stay under
    the JVM's 64KB bytecode method limit (all share attributes set by the action):
      - edit-view.jsp: Read-only demographic display
      - edit-form-personal.jsp: Edit form personal info, address, HIN
      - edit-form-clinical.jsp: Roster, consent, programs, notes
    A 4th include (zdemographicfulltitlesearch.jsp) is self-contained.

    @since 2026-04-04
--%>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ page import="io.github.carlos_emr.carlos.carlosrx.RxPageResolver" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<%@ taglib uri="/WEB-INF/special_tag.tld" prefix="special" %>
<%-- The shared demographic-field-length-limits.jspf static include declares carlos. --%>
<c:set var="ctx" value="${ pageContext.request.contextPath }"/>
<%-- Retrieve all variables from request attributes (set by DemographicEdit2Action) --%>
<%
    String demographic_no = (String) request.getAttribute("demographic_no");
    Demographic demographic = (Demographic) request.getAttribute("demographic");
    String usSigned = (String) request.getAttribute("usSigned");
    boolean privateConsentEnabled = Boolean.TRUE.equals(request.getAttribute("privateConsentEnabled"));
    String dateString = (String) request.getAttribute("dateString");
    String noteReason = (String) request.getAttribute("noteReason");
    String currentProgram = (String) request.getAttribute("currentProgram");
    boolean isMobileOptimized = Boolean.TRUE.equals(request.getAttribute("isMobileOptimized"));
    String prov = (String) request.getAttribute("prov");
    String curProvider_no = (String) request.getAttribute("curProvider_no");
    String userfirstname = (String) request.getAttribute("userfirstname");
    String userlastname = (String) request.getAttribute("userlastname");
    String apptProvider = (String) request.getAttribute("apptProvider");
    String appointment = (String) request.getAttribute("appointment");
    CarlosProperties oscarProps = (CarlosProperties) request.getAttribute("oscarProps");

    String rootContextPath = request.getContextPath();
    String demoPath = rootContextPath + "/demographic/";
    String printEnvelope, printLbl, printAddressLbl, printChartLbl, printSexHealthLbl, printHtmlLbl, printLabLbl;
    if (oscarProps != null && "true".equals(oscarProps.getProperty("new_label_print"))) {
        printEnvelope = demoPath + "ViewPrintEnvelope?demos=";
        printLbl = demoPath + "ViewPrintDemoLabel?demographic_no=";
        printAddressLbl = demoPath + "ViewPrintAddressLabel?demographic_no=";
        printChartLbl = demoPath + "ViewPrintDemoChartLabel?demographic_no=";
        printSexHealthLbl = demoPath + "ViewPrintDemoChartLabel?labelName=SexualHealthClinicLabel&demographic_no=";
        printHtmlLbl = demoPath + "ViewDemographicLabelPrintSetting?demographic_no=";
        printLabLbl = demoPath + "ViewPrintClientLabLabel?demographic_no=";
    } else {
        printEnvelope = rootContextPath + "/report/GenerateEnvelopes?demos=";
        printLbl = demoPath + "printDemoLabelAction?demographic_no=";
        printAddressLbl = demoPath + "printDemoAddressLabelAction?demographic_no=";
        printChartLbl = demoPath + "printDemoChartLabelAction?demographic_no=";
        printSexHealthLbl = demoPath + "printDemoChartLabelAction?labelName=SexualHealthClinicLabel&demographic_no=";
        printHtmlLbl = demoPath + "ViewDemographicLabelPrintSetting?demographic_no=";
        printLabLbl = demoPath + "printClientLabLabelAction?demographic_no=";
    }

    // DemographicEdit2Action decides this through WaitingListAvailabilityService: the
    // link shows while the feature is on and any current list exists (issue #4229).
    boolean waitingListLinkVisible = Boolean.TRUE.equals(request.getAttribute("waitingListLinkVisible"));

    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    java.util.ResourceBundle oscarResources = LocaleUtils.getBundle(request.getLocale());

%>
<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>
<jsp:useBean id="apptMainBean" class="io.github.carlos_emr.AppointmentMainBean" scope="session"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="demographic.demographiceditdemographic.title"/></title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM" value="true">
            <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/css/healthCareTeam.css"/>
        </oscar:oscarPropertiesCheck>

        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%=request.getContextPath()%>/share/calendar/calendar.css" title="win2k-cold-1"/>

        <link rel="stylesheet" href="<%=request.getContextPath() %>/demographic/demographiceditdemographic.css"
              type="text/css"/>

        <link rel="stylesheet" href="${pageContext.request.contextPath}/demographic/master-record-forms.css?v=202608-2"/>
        <!-- main calendar program -->
        <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>
        <script type="text/javascript" src="<%=request.getContextPath()%>/share/calendar/calendar.js" integrity="sha384-60uRzsSJmOa61IeRhpvfrK4aurAGKFw9gbvkgzOdWr1BhqmRYkELNs0khcLeq+UR"></script>

        <!-- language for the calendar -->
        <%@ include file="record-calendar-language.jspf" %>

        <!-- the following script defines the Calendar.setup helper function, which makes
       adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="<%=request.getContextPath()%>/share/calendar/calendar-setup.js" integrity="sha384-nvRf3zWn109quQjToIyEU/HpAS96CI3dmmo4guOIhd8mpt0eIpPs98bM3WkXQO2n"></script>

        <script type="text/javascript" src="<%=request.getContextPath()%>/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/demographic/eligibilityDialog.js" integrity="sha384-E+O92F53hvPwKLhCrOvOw+iKRaS5mVwdUAuW6nox6Im+t/VdjIZtw2jekFTGiOOs"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/js/demographic/custom-selects.js" integrity="sha384-kj97obCmkUFnRG9Khtatsj0Z9nJaPBM9ft65vjyGsYJODOL+cVvHf4GNbe5HZH2N"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/js/demographic/master-record.js" integrity="sha384-xlBPigSZjalDOcs0AZEV9xVQyK/jikJd6dezz2lfDJYY34AlEONJ2eIbPE3ujZqz"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js" integrity="sha384-vN9dM5J4ospaq8CZuqeh1D+AeQ02LkUodsWOLny6SYTZ6YRNIPkxArDWRU+T/d6B"></script>
        <script type="text/javascript" src="<%=request.getContextPath() %>/js/check_hin.js" integrity="sha384-UK2gkt/XKuab4squS7DSA4CFubV0f/2rlZkPPfKEuRGxUwgoav4K5zY9d2FfEipy"></script>
        <%@ include file="/WEB-INF/jspf/demographic-field-length-limits.jspf" %>
        <script src="${pageContext.request.contextPath}/js/demographic/record-inputs.js" integrity="sha384-aF3G4u4qLe4iYA/GN1zQbsVb+mgAuiQuR9mhAJcXMHOAyDQ1RbXoN18VroVoShOm"></script>

        <script type="text/javascript" src="<%=request.getContextPath() %>/js/popup.js" integrity="sha384-GO2F6MfDLrEJ1mBYYSZU003fNMJLeynsCci6K5G62yv3dBgSYqnT3WuUVpoyYAPq"></script>

        <% if (isMobileOptimized) { %>
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/mobile/editdemographicstyle.css">
        <% } %>

        <!--popup menu for encounter type -->
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/popupmenu.js" integrity="sha384-4SP+6LqgYmgMih3k/ZwK/8VP8isiL7tK6njEUxw842g2AitBeTJNxMJ1ezDy8FVy"
                type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/menutility.js" integrity="sha384-jZ4kOU0+Bw6RLGU0DJQ9HpoI3t8ZzXpfPQVJ6zMMTA9J6hiY43V8zwrS41xC1QVi"
                type="text/javascript"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/record-navigation.js" integrity="sha384-PoVY0HUuuQt/26yUPmZsoa33kwTfBs5lZGv4dac4I6MvZo6jJrReFO1T+atQ8sSS"
                data-validate-postal="${recordScripts.validatePostal}"
                data-msg-invalid-postal-code="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidPostalCode")) %>"
                data-open-encounter-in-tab="${recordScripts.openEncounterInTab}"
                data-context-path="${pageContext.request.contextPath}"></script>

        <!-- Localized record labels -->
        <script src="${pageContext.request.contextPath}/js/demographic/record-labels-and-alerts.js" integrity="sha384-C6yguslzYD/xggEIkZPx/FhqblD+OeA/g7RlzWh+q/MrzaAMUql4Zw8N1QarjWWb"
                data-msg-wrong-d-o-b="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgWrongDOB")) %>"
                data-msg-name-required="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgNameRequired")) %>"
                data-msg-wrong-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgWrongDate")) %>"
                data-msg-wrong-h-i-n="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgWrongHIN")) %>"
                data-msg-blank-roster="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgBlankRoster")) %>"
                data-msg-forbidden-roster-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgForbiddenRosterDate")) %>"
                data-msg-leave-blank="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgLeaveBlank")) %>"
                data-msg-wrong-roster-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgWrongRosterDate")) %>"
                data-msg-wrong-roster-enrolled-to="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgWrongRosterEnrolledTo")) %>"
                data-msg-wrong-roster-termination-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgWrongRosterTerminationDate")) %>"
                data-msg-no-termination-reason="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgNoTerminationReason")) %>"
                data-msg-wrong-patient-status-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.search.msgWrongPatientStatusDate")) %>"
                data-msg-wrong-referral="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgWrongReferral")) %>"
                data-msg-prompt-status="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgPromptStatus")) %>"
                data-msg-invalid-entry="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgInvalidEntry")) %>"
                data-btn-cancel="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("global.btnCancel")) %>"
                data-btn-back="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("global.btnBack")) %>"
                data-msg-confirm-clear-consent="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgConfirmClearConsent")) %>"
                data-msg-confirm-enrolled-to-m-r-p="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgConfirmEnrolledToMRP")) %>"
                data-msg-confirm-clear-enrolled-to="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgConfirmClearEnrolledTo")) %>"
                data-msg-ajax-error="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgAjaxError")) %>"
                data-msg-health-card-not-checked="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.healthCard.notChecked")) %>"
                data-msg-health-card-not-checked-reason="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.healthCard.notCheckedReason")) %>"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/record-validation.js" integrity="sha384-N78LJUhPmYNYsDcYQrZIlZCi96CaVmPNKMY30DqZdxBJtZBUyT/KIhNq5GGSriw7"
                data-check-referral="${recordScripts.checkReferral}"></script>
        <security:oscarSec roleName="<%= roleName$ %>" objectName="_eChart" rights="r" reverse="<%= false %>" >
            <script src="${pageContext.request.contextPath}/js/demographic/record-encounter.js" integrity="sha384-vTkMA1qI4K/CT/3+H9aj22ROpb0H+J6ZrKpuG0VZfKyOXD/O8SKIcCoi0CyNOFQf"
                data-context-path="${pageContext.request.contextPath}"></script>
            <%if (oscarProps.getProperty("workflow_enhance")!=null && oscarProps.getProperty("workflow_enhance").equals("true")) {%>
            <script src="${pageContext.request.contextPath}/js/demographic/record-appointments.js" integrity="sha384-POuY8kWNtoWX3dAlvamHBKGI76nuFy7LlK5XabPkDLUcKtOZfJIA3G05Eops6loc"></script>
            <% } %>
        </security:oscarSec>
        <script src="${pageContext.request.contextPath}/js/demographic/record-details.js" integrity="sha384-m4K/mH+EAfLDDOGHiitRZKzWNIvtj+5rq+IZSASB+NLgYGsZ3izW4d9tEGz2nbz6"
                data-patient="<carlos:encode value='<%= demographic_no %>' context="htmlAttribute"/>"
                data-current-program="<%= SafeEncode.forHtmlAttribute(currentProgram) %>"
                data-context-path="${pageContext.request.contextPath}"></script>
        <%@ include file="record-extension.jspf" %>
            <%
            if("true".equals(oscarProps.getProperty("iso3166.2.enabled"))) {
            %>
        <script src="${pageContext.request.contextPath}/js/demographic/record-provinces.js" integrity="sha384-cIBbJu0yFB4Hbq9CPJnJEwTmeU8VlsEVjlutEaZDB0dabx/HACEm4zPSSkpXF26h"
                data-province="<carlos:encode value='<%= demographic.getProvince() %>' context="htmlAttribute"/>"
                data-residential-province="<carlos:encode value='<%= demographic.getResidentialProvince() %>' context="htmlAttribute"/>"
                data-default-province="${carlos:forHtmlAttribute(recordScripts.defaultProvince)}"
                data-context-path="${pageContext.request.contextPath}"></script>
        <% } %>
        <script src="${pageContext.request.contextPath}/js/demographic/province-lists.js" integrity="sha384-PQodwyYMsk8Ck7O3mVqz++v9qmyuyyHg813enNnP3Wu7jg5udCzhV5Wl1fT0rUwO"
                data-context-path="${pageContext.request.contextPath}"></script>
    </head>
    <body data-record-load="record"
          topmargin="0" leftmargin="0" rightmargin="0" id="demographiceditdemographic">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div><source:cdsSourceFields demographicNo="${requestScope.demographic_no}" category="Demographics"/></div>
    <!-- Bootstrap dismissible alert container -->
    <div id="carlos-alert-container" aria-live="polite"
         style="position:fixed;top:10px;left:50%;transform:translateX(-50%);z-index:9999;min-width:300px;max-width:600px;"></div>
    <%-- Keep the raw entity available to legacy form fragments only. --%>
    <%
        pageContext.setAttribute("demographic", demographic, PageContext.PAGE_SCOPE);
    %>
    <main id="editDemographicWrapper" class="${requestScope.patientPhoneEdit ? 'editing' : ''}">
        <table role="presentation" class="MainTable" id="scrollNumber1" name="encounterTable">
            <colgroup><col class="record-rail"><col></colgroup>
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn" colspan="2">
                    <header class="TopStatusBar d-flex align-items-center flex-wrap">
                        <h1 class="patient-header-name"><carlos:encode value="${masterRecord.lastName}" context="html"/>, <carlos:encode value="${masterRecord.firstName}" context="html"/></h1>
                        <span class="patient-header-details">
                            <carlos:encode value="${masterRecord.sexLabel}" context="html"/> &middot;
                            <carlos:encode value="${masterRecord.age}" context="html"/> &middot;
                            <fmt:message key="demographic.demographicaddrecordhtm.formDOB"/>: <carlos:encode value="${masterRecord.birthDate}" context="html"/>
                        </span>
                        <c:if test="${not empty masterRecord.hin}">
                            <span class="patient-header-hin">
                                <fmt:message key="demographic.patient.context.hin"/>: <carlos:encode value="${masterRecord.hin}" context="html"/>
                                <c:if test="${not empty masterRecord.version}">&nbsp;<carlos:encode value="${masterRecord.version}" context="html"/></c:if>
                            </span>
                        </c:if>
                        <span class="patient-header-appt">
                            <i class="fa-regular fa-calendar" aria-hidden="true"></i>
                            <fmt:message key="demographic.demographiceditdemographic.msgNextAppt"/>:
                            <c:choose>
                                <c:when test="${masterRecord.appointmentUnavailable}"><fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></c:when>
                                <c:when test="${empty masterRecord.nextAppointment}"><fmt:message key="global.none"/></c:when>
                                <c:otherwise><carlos:encode value="${masterRecord.nextAppointment}" context="html"/></c:otherwise>
                            </c:choose>
                        </span>
                    </header>
                </td>
            </tr>
            <c:if test="${not empty fn:trim(requestScope.alert)}">
                <tr class="record-alert-row">
                    <td colspan="2">
                        <section id="alert" class="record-patient-alert" aria-labelledby="record-alert-title">
                            <h2 id="record-alert-title">
                                <i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
                                <fmt:message key="demographic.demographiceditdemographic.formAlert"/>
                            </h2>
                            <p><carlos:encode value="${requestScope.alert}" context="html"/></p>
                        </section>
                    </td>
                </tr>
            </c:if>
            <tr>
                <td class="MainTableLeftColumn" valign="top">
                    <button type="button" id="recordShortcuts" aria-expanded="false" aria-controls="recordLinks" hidden>
                        <i class="fa-solid fa-bars" aria-hidden="true"></i>
                        <fmt:message key="demographic.demographicsearchresults.module"/>
                    </button>
                    <nav id="recordLinks">
                    <table role="presentation" class="w-100" id="appt_table">
                        <tr class="Header">
                            <td><h2><i class="fa-solid fa-calendar-days" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgAppt"/></h2></td>
                        </tr>
                        <tr id="appt_hx">
                            <td><a
                                    href='<%= request.getContextPath() %>/demographic/DemographicApptHistory?demographic_no=<%=demographic.getDemographicNo()%>&orderby=appttime&dboperation=appt_history&limit1=0&limit2=25'><fmt:message key="demographic.demographiceditdemographic.btnApptHist"/></a>
                            </td>
                        </tr>

                        <%
                            if (waitingListLinkVisible) {
                        %>
                        <tr>
                            <td><a
                                    href="<%= request.getContextPath() %>/waitinglist/SetupDisplayPatientWaitingList?demographic_no=<%=demographic.getDemographicNo()%>">
                                <fmt:message key="demographic.demographiceditdemographic.msgWaitList"/></a>
                            </td>
                        </tr>
                    </table>
                    <table role="presentation" class="w-100">
                        <%}%>
                        <security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="r">
                            <tr class="Header">
                                <td><h2><i class="fa-solid fa-file-invoice-dollar" aria-hidden="true"></i> <fmt:message key="admin.admin.billing"/></h2></td>
                            </tr>
                            <tr>
                                <td>
                                    <%
                                        if ("ON".equals(prov)) {
                                    %>
                                    <c:set var="__encBillingHistoryDemoNo"><carlos:encode value='<%= String.valueOf(demographic.getDemographicNo()) %>' context="uriComponent"/></c:set>
                                    <c:set var="__encBillingHistoryUrl" value="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingONHistory?demographic_no=${__encBillingHistoryDemoNo}" />
                                    <a href="${carlos:forHtmlAttribute(__encBillingHistoryUrl)}"
                                       data-popup="page" data-height="500" data-width="800">
                                        <fmt:message key="demographic.demographiceditdemographic.msgBillHistory"/></a>
                                    <%
                                    } else {
                                    %>
                                    <c:set var="__encInvoiceDemoNo"><carlos:encode value='<%= String.valueOf(demographic.getDemographicNo()) %>' context="uriComponent"/></c:set>
                                    <c:set var="__encInvoiceUrl" value="${pageContext.request.contextPath}/billing/CA/BC/reprocessBill?filterPatient=true&demographicNo=${__encInvoiceDemoNo}" />
                                    <a href="${carlos:forHtmlAttribute(__encInvoiceUrl)}"
                                       data-popup="page" data-height="800" data-width="1000">
                                        <fmt:message key="demographic.demographiceditdemographic.msgInvoiceList"/></a>


                                    <br/>
                                    <fmt:message key="demographic.demographiceditdemographic.btnCheckElig" var="eligibilityTitle"/>
                                    <fmt:message key="global.btnClose" var="eligibilityClose"/>
                                    <fmt:message key="inboxhub.form.ajaxError" var="eligibilityError"/>
                                    <button type="button" id="checkEligibility" class="eligibility-trigger" aria-haspopup="dialog"
                                            aria-controls="menu2" aria-expanded="false"><carlos:encode value="${eligibilityTitle}"/></button>
                                    <%-- Kept out of table layout even before JavaScript loads; the dialog moves it to body. --%>
                                    <div id="menu2" style="display:none"
                                         data-url="${carlos:forHtmlAttribute(ctx)}/billing/CA/BC/ManageTeleplan"
                                         data-demographic="${carlos:forHtmlAttribute(demographic.demographicNo)}"
                                         data-title="${carlos:forHtmlAttribute(eligibilityTitle)}"
                                         data-close="${carlos:forHtmlAttribute(eligibilityClose)}"
                                         data-error="${carlos:forHtmlAttribute(eligibilityError)}">
                                        <output id="search_spinner"><fmt:message key="demographic.demographiceditdemographic.msgLoading"/></output>
                                        <span id="returnTeleplanMsg"></span>
                                    </div>
                                    <%}%>
                                </td>
                            </tr>
                            <tr>
                                <td><c:url var="masterRecordLink2" value="/billing">
                                        <c:param name="billRegion" value='<%= prov %>'/>
                                        <c:param name="billForm" value='<%= oscarProps.getProperty("default_view") %>'/>
                                        <c:param name="hotclick" value=""/>
                                        <c:param name="appointment_no" value="0"/>
                                        <c:param name="demographic_no" value='<%= String.valueOf(demographic.getDemographicNo()) %>'/>
                                        <c:param name="providerview" value='<%= demographic.getProviderNo() %>'/>
                                        <c:param name="user_no" value='<%= curProvider_no %>'/>
                                        <c:param name="apptProvider_no" value="none"/>
                                        <c:param name="appointment_date" value='<%= dateString %>'/>
                                        <c:param name="start_time" value="00:00:00"/>
                                        <c:param name="bNewForm" value="1"/>
                                        <c:param name="status" value="t"/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink2)}"
                                        data-popup="page" data-height="700" data-width="1000"
                                        title="<fmt:message key="demographic.demographiceditdemographic.msgBillPatient"/>"><fmt:message key="demographic.demographiceditdemographic.msgCreateInvoice"/></a></td>
                            </tr>
                            <%
                                if ("ON".equals(prov)) {
                            %>
                            <%-- Ontario hospital (shortcut) billing. This sidebar link is the
                                 page's only opener: #654 dropped it with the rest of the
                                 sidebar billing links, which left billingShortcutPg1View
                                 unreachable (#5055). billForm prefers hospital_view, as
                                 BillingShortcutPg2Service does when it reopens page 1. --%>
                            <tr>
                                <td><c:url var="masterRecordHospitalBilling" value="/billing/CA/ON/billingShortcutPg1View">
                                        <c:param name="billRegion" value='<%= prov %>'/>
                                        <c:param name="billForm" value='<%= oscarProps.getProperty("hospital_view", oscarProps.getProperty("default_view")) %>'/>
                                        <c:param name="hotclick" value=""/>
                                        <c:param name="appointment_no" value="0"/>
                                        <c:param name="demographic_no" value='<%= String.valueOf(demographic.getDemographicNo()) %>'/>
                                        <c:param name="providerview" value='<%= demographic.getProviderNo() %>'/>
                                        <c:param name="user_no" value='<%= curProvider_no %>'/>
                                        <c:param name="apptProvider_no" value="none"/>
                                        <c:param name="appointment_date" value='<%= dateString %>'/>
                                        <c:param name="start_time" value="00:00:00"/>
                                        <c:param name="bNewForm" value="1"/>
                                        <c:param name="status" value="t"/>
                                    </c:url>
                                    <a id="hospitalBillingLink" href="${carlos:forHtmlAttribute(masterRecordHospitalBilling)}"
                                        data-popup="page" data-height="700" data-width="1000"
                                        title="<fmt:message key="demographic.demographiceditdemographic.msgBillPatient"/>"><fmt:message key="demographic.demographiceditdemographic.msgHospitalBilling"/></a></td>
                            </tr>
                            <%
                                }
                            %>

                        </security:oscarSec>
                        <tr class="Header">
                            <td><h2><i class="fa-solid fa-stethoscope" aria-hidden="true"></i> <fmt:message key="encounter.Index.clinicalModules"/></h2></td>
                        </tr>
                        <tr>
                            <td><c:url var="masterRecordLink3" value="/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests">
                                        <c:param name="de" value='<%= String.valueOf(demographic.getDemographicNo()) %>'/>
                                        <c:param name="proNo" value='<%= demographic.getProviderNo() %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink3)}"
                                    data-popup="page" data-height="700" data-width="960"><fmt:message key="demographic.demographiceditdemographic.btnConsultation"/></a></td>
                        </tr>

                        <tr>
                            <td><c:url var="masterRecordLink4" value="<%= SafeEncode.forHtmlAttribute(RxPageResolver.prescribe(LoggedInInfo.getLoggedInInfoFromSession(request))) %>">
                                        <c:param name="providerNo" value='<%= curProvider_no %>'/>
                                        <c:param name="demographicNo" value='<%= demographic_no %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink4)}"
                                    data-popup="prescription" data-height="700" data-width="1027"><fmt:message key="global.prescriptions"/></a>
                            </td>
                        </tr>

                        <security:oscarSec roleName="<%=roleName$%>" objectName="_eChart"
                                           rights="r" reverse="<%=false%>">
                                <tr>
                                    <td>
                                        <c:url var="masterRecordLink5" value="/encounter/IncomingEncounter">
                                        <c:param name="providerNo" value='<%= curProvider_no %>'/>
                                        <c:param name="appointmentNo" value="${requestScope.appointment}"/>
                                        <c:param name="demographicNo" value='<%= demographic_no %>'/>
                                        <c:param name="curProviderNo" value=""/>
                                        <c:param name="reason" value='<%= noteReason %>'/>
                                        <c:param name="encType" value="telephone encounter with client"/>
                                        <c:param name="userName" value='<%= userfirstname + " " + userlastname %>'/>
                                        <c:param name="curDate" value='<%= dateString %>'/>
                                        <c:param name="appointmentDate" value=""/>
                                        <c:param name="startTime" value=""/>
                                        <c:param name="status" value=""/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink5)}"
                                           data-popup="chart" data-height="710" data-width="1024"
                                           title="<fmt:message key="demographic.demographiceditdemographic.btnEChart"/>">
                                            <fmt:message key="demographic.demographiceditdemographic.btnEChart"/></a>
                                    </td>
                                </tr>
                            <tr>
                                <td><c:url var="masterRecordLink6" value="/prevention/ViewPreventionIndex">
                                        <c:param name="demographic_no" value='<%= demographic_no %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink6)}"
                                        data-popup="page" data-height="700" data-width="960">
                                    <fmt:message key="encounter.LeftNavBar.Prevent"/></a></td>
                            </tr>
                        </security:oscarSec>
                        <tr>
                            <td>
                                <c:url var="masterRecordLink7" value="/tickler/ViewTicklerMain">
                                        <c:param name="demoview" value='<%= demographic_no %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink7)}"
                                        data-popup="page" data-height="700" data-width="1000">
                                    <fmt:message key="global.tickler"/></a>
                            </td>
                        </tr>


                        <% if (oscarProps.getProperty("clinic_no", "").startsWith("1022")) { // quick hack to make Dr. Hunter happy
                        %>
                        <tr>
                            <td><c:url var="masterRecordLink8" value="/form/forwardshortcutname">
                                        <c:param name="formname" value="AR1"/>
                                        <c:param name="demographic_no" value="${requestScope.demographic.demographicNo}"/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink8)}"
                                    data-popup="page" data-height="700" data-width="1000">AR1</a>
                            </td>
                        </tr>
                        <tr>
                            <td><c:url var="masterRecordLink9" value="/form/forwardshortcutname">
                                        <c:param name="formname" value="AR2"/>
                                        <c:param name="demographic_no" value="${requestScope.demographic.demographicNo}"/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink9)}"
                                    data-popup="page" data-height="700" data-width="1000">AR2</a>
                            </td>
                        </tr>
                        <% } %>
                    <tr class="Header">
                            <td><h2><i class="fa-solid fa-folder-open" aria-hidden="true"></i> <fmt:message key="encounter.Index.clinicalResources"/></h2></td>
                        </tr>
                        <special:SpecialPlugin moduleName="inboxmnger">
                            <tr>
                                <td>

                                    <c:url var="masterRecordLink10" value="/mod/docmgmtComp/DocList">
                                        <c:param name="method" value="list"/>
                                        <c:param name="demographic_no" value='<%= demographic_no %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink10)}"
                                       data-record-click="inbox">Inbox
                                        Manager</a><br>
                                </td>
                            </tr>
                        </special:SpecialPlugin>
                        <special:SpecialPlugin moduleName="inboxmnger" reverse="true">
                            <tr>
                                <td>
                                    <c:url var="masterRecordLink11" value="/documentManager/ViewDocumentReport">
                                        <c:param name="function" value="demographic"/>
                                        <c:param name="doctype" value="lab"/>
                                        <c:param name="functionid" value='<%= String.valueOf(demographic.getDemographicNo()) %>'/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink11)}"
                                       data-popup="page" data-height="710" data-width="970"><fmt:message key="demographic.demographiceditdemographic.msgDocuments"/></a></td>
                            </tr>
                            <c:if test="${masterRecord.documentBrowser}">
                            <tr>
                                <td>
                                    <c:url var="masterRecordLink12" value="/documentManager/ViewDocumentBrowser">
                                        <c:param name="function" value="demographic"/>
                                        <c:param name="doctype" value="lab"/>
                                        <c:param name="functionid" value='<%= String.valueOf(demographic.getDemographicNo()) %>'/>
                                        <c:param name="categorykey" value="private"/>
                                    </c:url>
                                    <a href="${carlos:forHtmlAttribute(masterRecordLink12)}"
                                       data-popup="page" data-height="710" data-width="970"><fmt:message key="demographic.demographiceditdemographic.msgDocumentBrowser"/></a></td>
                            </tr>
                            </c:if>
                        </special:SpecialPlugin>
                        <tr>
                            <td><a
                                    href="<%= request.getContextPath() %>/eform/efmpatientformlist?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&apptProvider=<carlos:encode value='<%= apptProvider != null ? apptProvider : "" %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment != null ? appointment : "" %>' context="uriComponent"/>"><fmt:message key="demographic.demographiceditdemographic.btnEForm"/></a></td>
                        </tr>

                    </table>
                    </nav>
                </td>
                <td class="MainTableRightColumn" valign="top">
                    <!-- A list used in the mobile version for users to pick which information they'd like to see -->
                    <div id="mobileDetailSections" style="display:<%=(isMobileOptimized)?"block":"none"%>;">
                        <ul class="wideList">
                            <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="demographic"><fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></button></li>
                            <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="contactInformation"><fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></button></li>
                            <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="otherContacts,otherContacts2"><fmt:message key="demographic.demographiceditdemographic.msgOtherContacts"/></button></li>
                            <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="healthInsurance"><fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></button></li>
                            <li>
                                <button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="patientClinicStatus,clinicStatus"><fmt:message key="demographic.demographiceditdemographic.msgClinicStatus"/></button></li>
                            <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="notes"><fmt:message key="demographic.demographiceditdemographic.formNotes"/></button></li>
                        </ul>
                    </div>
                    <%-- The search refuses a user without the right; its error page would show inside this one. --%>
                    <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_search" rights="r">
                        <c:set var="patientSearchAllowed" value="${true}"/>
                    </security:oscarSec>
                    <table role="presentation" class="w-100">
                        <c:if test="${patientSearchAllowed}">
                        <tr id="searchTable">
                            <td>
                                <jsp:include page="/demographic/ViewZdemographicFullTitleSearch"/>
                            </td>
                        </tr>
                        </c:if>
                        <tr>
                            <td>
                                <form method="post" name="updatedelete" id="updatedelete"
                                      action="<%=request.getContextPath()%>/demographic/DemographicUpdate"
                                      data-record-submit="check-type-in-edit" autocomplete="off">
                                    <input type="hidden" name="demographic_no"
                                           value="<%=demographic.getDemographicNo()%>">
                                    <%-- The record version this form was rendered from (issue #4225): a save from a
                                         form opened before another user's save is refused, not applied over it. --%>
                                    <input type="hidden" name="demographicVersion"
                                           value="<carlos:encode value='${demographicEditVersion}' context="htmlAttribute"/>">
                                    <table role="presentation" class="demographicDetail w-100">
                                        <tr>
                                            <td>
                                                <div class="demo-toolbar d-flex flex-wrap align-items-center gap-2">
                                                    <div class="demo-toolbar-id me-auto">
                                                        <h2><fmt:message key="encounter.Index.masterFile"/></h2>
                                                        <c:forEach var="chart" items="${masterRecord.charts}" varStatus="row">
                                                            <c:if test="${not row.first}">, </c:if>
                                                            <c:choose>
                                                                <c:when test="${chart.link}">
                                                                    <c:url var="recordUrl" value="/demographic/DemographicEdit">
                                                                        <c:param name="demographic_no" value="${chart.number}"/>
                                                                    </c:url>
                                                                    <a href="${carlos:forHtmlAttribute(recordUrl)}">#<carlos:encode value="${chart.number}" context="html"/></a>
                                                                </c:when>
                                                                <c:otherwise>#<carlos:encode value="${chart.number}" context="html"/></c:otherwise>
                                                            </c:choose>
                                                        </c:forEach>
                                                        <c:if test="${masterRecord.charts.size() gt 1}">
                                                            <span class="small"><fmt:message key="demographic.merged.reviewSourceCharts"/></span>
                                                        </c:if>
                                                    </div>
                                                    <c:if test="${patientSearchAllowed}">
                                                        <button type="button" id="masterRecordSearch" class="btn btn-sm btn-primary"
                                                                aria-controls="searchTable" aria-expanded="false">
                                                            <i class="fa-solid fa-magnifying-glass" aria-hidden="true"></i>
                                                            <fmt:message key="demographic.demographiceditdemographic.searchPatient"/>
                                                        </button>
                                                    </c:if>
                                                    <fmt:message key="demographic.demographiceditdemographic.showAllFields" var="showFields"/>
                                                    <fmt:message key="demographic.demographiceditdemographic.hideEmptyFields" var="hideFields"/>
                                                    <button type="button" id="toggleEmptyFields" class="btn btn-sm btn-primary"
                                                            aria-controls="viewDemographics2" aria-expanded="false" hidden
                                                            data-show-text="${carlos:forHtmlAttribute(showFields)}" data-hide-text="${carlos:forHtmlAttribute(hideFields)}">
                                                        <i class="fa-solid fa-list" aria-hidden="true"></i>
                                                        <span><carlos:encode value="${showFields}" context="html"/></span>
                                                    </button>
                                                    <security:oscarSec roleName="<%=roleName$%>" objectName="_demographic" rights="w">
                                                        <c:set var="masterRecordEditable" value="${masterRecord.head}" scope="request"/>
                                                        <c:if test="${requestScope.masterRecordEditable}">
                                                            <button type="button" id="editBtn" aria-controls="editDemographic" class="btn btn-sm btn-primary demo-toolbar-btn">
                                                                <i class="fa-solid fa-pen-to-square" aria-hidden="true"></i>
                                                                <fmt:message key="demographic.demographiceditdemographic.msgEdit"/>
                                                            </button>
                                                            <button type="button" id="closeBtn" aria-controls="viewDemographics2" class="btn btn-sm btn-primary demo-toolbar-btn" style="display:none;"><fmt:message key="global.btnClose"/></button>
                                                        </c:if>
                                                    </security:oscarSec>
                                                </div>
                                            </td>
                                        </tr>
                                        <%-- Print label URLs already computed in preamble --%>
                                        <%if (oscarProps.getProperty("workflow_enhance") != null && oscarProps.getProperty("workflow_enhance").equals("true")) {%>

                                        <tr>
                                            <td>
                                                <div class="record-actions d-flex flex-wrap align-items-start gap-1">
                                                <input type="hidden" name="displaymode"
                                                       value="Update Record">
                                                <input type="hidden" name="dboperation"
                                                       value="update_record">
                                                <% if (io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService.mayReplaceLegacy(
                                                        io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                                                        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class),
                                                        () -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                                                                io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler.class).submissionEnabled())) { %>
                                                    <input type="button"
                                                           value="<fmt:message key="demographic.demographiceditdemographic.msgExport"/>"
                                                           data-record-click="open" data-url="<%= request.getContextPath() %>/form/cdsExport#patient=<%=SafeEncode.forUriComponent(demographic.getDemographicNo().toString())%>">
                                                <% } else { %>
                                                    <security:oscarSec roleName="<%=roleName$%>"
                                                           objectName="_demographicExport"
                                                           rights="r" reverse="<%=false%>">
                                                        <input type="button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.msgExport"/>"
                                                               data-record-click="open" data-url="<%= request.getContextPath() %>/demographic/DemographicExport?demographicNo=<%=demographic.getDemographicNo()%>">
                                                    </security:oscarSec>
                                                <% } %>
                                                <c:if test="${requestScope.masterRecordEditable}">
                                                    <span id="swipeButton" style="display: inline;">
                                                        <input type="button" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnSwipeCard"/>"
                                                               data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
                                                    </span>
                                                </c:if>
                                                <security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="r">
                                                    <a href="<%=request.getContextPath()%>/report/ViewGenerateLetters?demo=<carlos:encode value='<%= String.valueOf(demographic.getDemographicNo()) %>' context="uriComponent"/>" target="_blank" rel="noopener"><fmt:message key="report.GenerateLetters.title"/></a>
                                                </security:oscarSec>
                                                <details class="record-print">
                                                    <summary>
                                                        <i class="fa-solid fa-file-pdf" aria-hidden="true"></i>
                                                        <fmt:message key="demographic.demographiceditdemographic.pdfAndLabels"/>
                                                        <i class="fa-solid fa-chevron-down" aria-hidden="true"></i>
                                                    </summary>
                                                    <div class="d-flex align-items-center flex-wrap gap-1">
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFEnvelope"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printEnvelope%><%=demographic.getDemographicNo()%>">
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFLabel"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printLbl%><%=demographic.getDemographicNo()%>">
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFAddressLabel"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printAddressLbl%><%=demographic.getDemographicNo()%>">
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFChartLabel"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printChartLbl%><%=demographic.getDemographicNo()%>">
                                                        <%
                                                            if (oscarProps.getProperty("showSexualHealthLabel", "false").equals("true")) {
                                                        %>
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnCreatePublicHealthLabel"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printSexHealthLbl%><%=demographic.getDemographicNo()%>">
                                                        <% } %>
                                                        <input type="button" name="Button" size="110"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnPrintLabel"/>"
                                                               data-popup="page" data-height="600" data-width="800" data-popup-url="<%=printHtmlLbl%><%=demographic.getDemographicNo()%>">
                                                        <input type="button" size="110" name="Button"
                                                               value="<fmt:message key="demographic.demographiceditdemographic.btnClientLabLabel"/>"
                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="<%=printLabLbl%><%=demographic.getDemographicNo()%>">
                                                    </div>
                                                </details>
                                                </div>
                                            </td>
                                        </tr>
                                        <%} %>

                                        <tr>
                                            <td class="lightPurple"><!---new-->
                                                <%-- === Included fragments (each compiles as separate class) === --%>
                                                <jsp:include page="edit-view.jsp"/>
                                                <jsp:include page="edit-form-personal.jsp"/>
                                                <jsp:include page="edit-form-clinical.jsp"/>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
                <td class="MainTableBottomRowRightColumn"></td>
            </tr>
        </table>
    <dialog id="recordHistory" aria-labelledby="historyHeading">
            <h2 id="historyHeading"><fmt:message key="web.record.details.history"/></h2>
            <div aria-live="polite" aria-atomic="true" id="historyItems"></div>
            <button type="button" class="btn btn-primary"><fmt:message key="global.btnClose"/></button>
        </dialog>
        <span hidden id="historyLoading"><fmt:message key="demographic.demographiceditdemographic.msgLoading"/></span>
        <span hidden id="historyEmpty"><fmt:message key="global.none"/></span>
        <span hidden id="historyUnavailable"><fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></span>
        <%@ include file="record-labels.jspf" %>
        </main>
    <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_WAITING_LIST" value="true">
        <script src="${pageContext.request.contextPath}/js/demographic/waiting-list-calendar.js" integrity="sha384-oaav1VmiHJI+zI5upPkPvTvCjl9D97X7+Ibf9IGK83Rvg0CIKF4u3M/WriWXVBqh"></script>
    <c:set var="__enc_3"><carlos:encode value='<%= demographic_no %>' context="uriComponent"/></c:set>
    </oscar:oscarPropertiesCheck>

    <script src="${pageContext.request.contextPath}/js/demographic/record-calendar.js" integrity="sha384-fF5p/hXV7NGRDfEf0UP05/3oVA/W1P9hzlyMWbsSW52WivGM84ImQat2LAaSa9cN"
                data-private-consent="${requestScope.privateConsentEnabled}"></script>
    </body>
</html>
