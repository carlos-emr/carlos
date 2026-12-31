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
<%-- add.jsp - Add Patient Demographic Form (Master Page)
    Served by DemographicAddController. Split into fragments to avoid JVM VerifyError.
    @since 2026-04-04
--%>
<%@ page import="java.util.*" %>

<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>

<%@ page import="io.github.carlos_emr.AppointmentMainBean" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>


<%@ page import="io.github.carlos_emr.carlos.commn.dao.*" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.ProvinceNames" %>



<%@ page import="io.github.carlos_emr.carlos.managers.ProgramManager2" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>


<%@ page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.phone.PhoneFieldKind" %>
<%@ page import="io.github.carlos_emr.carlos.phone.PhoneNumberParser" %>
<%@ page import="io.github.carlos_emr.carlos.phone.PhoneReadContext" %>
<%@ page import="io.github.carlos_emr.carlos.phone.PhoneReading" %>
<%@ page import="io.github.carlos_emr.carlos.phone.PhoneRoute" %>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<c:set var="ctx" value="${ pageContext.request.contextPath }"/>
<%-- Retrieve variables from request attributes (set by DemographicAddController) --%>
<%
    String curUser_no = (String) request.getAttribute("curUser_no");
    CarlosProperties oscarProps = (CarlosProperties) request.getAttribute("oscarProps");
    String prov = (String) request.getAttribute("prov");
    String curYear = (String) request.getAttribute("curYear");
    String curMonth = (String) request.getAttribute("curMonth");
    String curDay = (String) request.getAttribute("curDay");
    String billingCentre = (String) request.getAttribute("billingCentre");
    String defaultCity = (String) request.getAttribute("defaultCity");
    UserPropertyDAO userPropertyDAO = (UserPropertyDAO) request.getAttribute("userPropertyDAO");
    String HCType = (String) request.getAttribute("HCType");
    String defaultProvince = (String) request.getAttribute("defaultProvince");
    ProvinceNames pNames = (ProvinceNames) request.getAttribute("pNames");
    boolean privateConsentEnabled = Boolean.TRUE.equals(request.getAttribute("privateConsentEnabled"));
    String today = (String) request.getAttribute("today");
    List<Provider> doctors = (List<Provider>) request.getAttribute("doctors");
    List<Provider> nurses = (List<Provider>) request.getAttribute("nurses");
    List<Provider> midwifes = (List<Provider>) request.getAttribute("midwifes");
    ProviderDao providerDao = (ProviderDao) request.getAttribute("providerDao");
    DemographicDao demographicDao = (DemographicDao) request.getAttribute("demographicDao");
    WaitingListNameDao waitingListNameDao = (WaitingListNameDao) request.getAttribute("waitingListNameDao");
    EFormDao eformDao = (EFormDao) request.getAttribute("eformDao");
    ProgramDao programDao = (ProgramDao) request.getAttribute("programDao");
    ProgramManager pm = (ProgramManager) request.getAttribute("programManager");
    ProgramManager2 programManager2 = (ProgramManager2) request.getAttribute("programManager2");
    ProfessionalSpecialistDao professionalSpecialistDao = (ProfessionalSpecialistDao) request.getAttribute("professionalSpecialistDao");

    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    int nStrShowLen = 20;
    CarlosProperties props = oscarProps;
    java.util.Properties oscarVariables = oscarProps;
    java.util.Locale vLocale = request.getLocale();
    // searchMode and keyWord are declared by add-form-personal.jsp (included below)

    ResourceBundle oscarResources = LocaleUtils.getBundle(request.getLocale());
%>
<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>
<jsp:useBean id="apptMainBean" class="io.github.carlos_emr.AppointmentMainBean" scope="session"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><fmt:message key="demographic.demographicaddrecordhtm.title"/></title>

        <link href="<%= request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">

        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>

        <!-- Stylesheet for zdemographicfulltitlesearch.jsp -->
        <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/searchBox.css"/>

        <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css"/>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/demographic/master-record-forms.css?v=202608-2"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
        <script type="text/javascript" src="<%=request.getContextPath()%>/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-compat.js" integrity="sha384-UF6B4k1UGlk8lsiB98KivljFOtNXVgFk6TeGm+gid9FgfLrOANorfovo4HENmXoX"></script>
        <script src="${pageContext.request.contextPath}/js/demographic/registration-jquery.js" integrity="sha384-6j5osSCgcaCyfekf/224AGyKQd6L001nMuOICtir8FkklodJQBu0ncLylQ3GAgpe"></script>

        <!-- main calendar program -->
        <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js" integrity="sha384-60uRzsSJmOa61IeRhpvfrK4aurAGKFw9gbvkgzOdWr1BhqmRYkELNs0khcLeq+UR"></script>

        <!-- language for the calendar -->
        <%@ include file="record-calendar-language.jspf" %>

        <!-- calendar setup helper function -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js" integrity="sha384-nvRf3zWn109quQjToIyEU/HpAS96CI3dmmo4guOIhd8mpt0eIpPs98bM3WkXQO2n"></script>

        <script type="text/javascript" src="<%=request.getContextPath() %>/js/check_hin.js" integrity="sha384-UK2gkt/XKuab4squS7DSA4CFubV0f/2rlZkPPfKEuRGxUwgoav4K5zY9d2FfEipy"></script>

        <%@ include file="/WEB-INF/jspf/demographic-field-length-limits.jspf" %>
        <script src="${pageContext.request.contextPath}/js/demographic/record-inputs.js" integrity="sha384-aF3G4u4qLe4iYA/GN1zQbsVb+mgAuiQuR9mhAJcXMHOAyDQ1RbXoN18VroVoShOm"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/province-lists.js" integrity="sha384-PQodwyYMsk8Ck7O3mVqz++v9qmyuyyHg813enNnP3Wu7jg5udCzhV5Wl1fT0rUwO"
                data-context-path="${pageContext.request.contextPath}"></script>
        <script src="${pageContext.request.contextPath}/js/demographic/registration.js" integrity="sha384-OxzPwFLyDOyirl9KTX1BF5G29mWJk/Epcz3VM/sj+ZVvQfrdmwm9rjDnp2gH878I"
                data-validate-postal="${recordScripts.validatePostal}"
                data-iso-enabled="${recordScripts.isoEnabled}"
                data-msg-enrolled-to-required="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgEnrolledToRequired")) %>"
                data-msg-roster-date-required="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgRosterDateRequired")) %>"
                data-prompt-new-status="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.promptNewStatus")) %>"
                data-msg-invalid-entry="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidEntry")) %>"
                data-msg-invalid-d-o-b="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidDOB")) %>"
                data-msg-invalid-d-o-b-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidDOBDate")) %>"
                data-msg-invalid-h-i-n="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidHIN")) %>"
                data-msg-wrong-date="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgWrongDate")) %>"
                data-msg-sex-required="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgSexRequired")) %>"
                data-msg-name-required="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.demographiceditdemographic.msgNameRequired")) %>"
                data-msg-duplicate-unavailable="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.duplicateCheckUnavailable")) %>"
                data-msg-invalid-postal-code="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.msgInvalidPostalCode")) %>"
                data-confirm-duplicate-patient="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.confirmDuplicatePatient")) %>"
                data-confirm-clear-consent="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("demographic.add.confirmClearConsent")) %>"
                data-msg-wrong-d-o-b="<carlos:encode value='<%= oscarResources.getString("demographic.search.msgWrongDOB") %>' context="htmlAttribute"/>"
                data-msg-missing-fields="<carlos:encode value='<%= oscarResources.getString("demographic.demographicaddrecordhtm.msgMissingFields") %>' context="htmlAttribute"/>"
                data-default-province="${carlos:forHtmlAttribute(recordScripts.defaultProvince)}"
                data-context-path="${pageContext.request.contextPath}"></script>
    </head>

    <body id="addDemographicPage">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <main class="container-fluid p-0">
        <div class="card">
            <div class="card-header record-title">
                <h1 class="mb-0"><fmt:message key="demographic.demographicaddrecordhtm.msgMainLabel"/></h1>
            </div>
            <div class="card-body p-1">

                <%-- The search refuses a user without the right; its error page would show inside this one. --%>
                <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_search" rights="r">
                    <jsp:include page="/demographic/ViewZdemographicFullTitleSearch" />
                </security:oscarSec>

                <%-- Why the last submission was refused; the form below still holds its entries. --%>
                <c:if test="${missingRegistrationName or missingRegistrationSex or invalidConsent
                        or not empty hinDuplicateDemo or not empty fieldLengthValidationErrors}">
                <div id="registrationRefusal" class="alert alert-danger m-2" role="alert">
                    <c:choose>
                        <c:when test="${missingRegistrationName or missingRegistrationSex}">
                            <c:if test="${missingRegistrationName}">
                                <div><fmt:message key="demographic.demographiceditdemographic.msgNameRequired"/></div>
                            </c:if>
                            <c:if test="${missingRegistrationSex}">
                                <div><fmt:message key="demographic.add.msgSexRequired"/></div>
                            </c:if>
                        </c:when>
                        <c:when test="${invalidConsent}">
                            <fmt:message key="demographic.consent.invalidChoice"/>
                        </c:when>
                        <c:when test="${not empty hinDuplicateDemo}">
                            <strong><fmt:message key="demographic.demographicaddarecord.msgDuplicatedHINError"/></strong><br>
                            <fmt:message key="demographic.msgDuplicatedHINDetail"/>
                            <%-- In its own window: following it here would leave the entries behind. --%>
                            <a href="${ctx}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(hinDuplicateDemo.demographicNo)}"
                               target="_blank" rel="noopener"><carlos:encode value="${hinDuplicateDemo.lastName}, ${hinDuplicateDemo.firstName}"/></a>
                        </c:when>
                        <c:otherwise>
                            <strong><fmt:message key="demographic.demographicaddarecord.msgFieldsTooLong"/></strong>
                            <ul class="mb-0">
                                <c:forEach items="${fieldLengthValidationErrors}" var="fieldError">
                                    <li><carlos:encode value="${fieldError}"/></li>
                                </c:forEach>
                            </ul>
                        </c:otherwise>
                    </c:choose>
                </div>
                </c:if>

                <form method="post" id="adddemographic" name="adddemographic" action="${ctx}/demographic/DemographicAddRecord" novalidate class="needs-validation" data-record-submit="a-submit" autocomplete="off">
                    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                    <%-- One patient per rendering (issue #4225): a reload of the result page or a repeated
                         Add Record ends as the first registration did instead of adding the patient twice. --%>
                    <% String labPhone = request.getParameter("prefill_phone");
                       boolean fromLab = labPhone != null && !labPhone.isEmpty();
                       String shownHome = fromLab ? labPhone : (String) request.getAttribute("phonePrefix");
                       if (fromLab) {
                           PhoneReading reading = PhoneNumberParser.read(labPhone,
                                   PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM));
                           if (reading.outcome() != PhoneReading.Outcome.REFUSED && !reading.markedPreferred()) {
                               shownHome = reading.number().toString();
                           }
                       }
                       String phoneBinding = fromLab ? "lab" : "clinic:" + shownHome;
                       String submissionToken = null;
                       if (request.getAttribute("phoneMessagesByInput") != null) {
                           submissionToken = request.getParameter(FormSubmissionGuard.PARAMETER);
                           if (submissionToken != null && !submissionToken.isBlank()) {
                               // The refused claim was released. Reuse its exact original binding, including
                               // a missing binding from an older rendering, so a retry cannot create two patients.
                               phoneBinding = request.getParameter("homePhoneBinding");
                           }
                       }
                       if (submissionToken == null || submissionToken.isBlank()) {
                           submissionToken = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.DEMOGRAPHIC_ADD, phoneBinding);
                       }
                       request.setAttribute("shownHomePhone", shownHome); %>
                    <input type="hidden" name="homePhoneBinding" value="<%= SafeEncode.forHtmlAttribute(phoneBinding == null ? "" : phoneBinding) %>"/>
                    <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
                           value="<%= SafeEncode.forHtmlAttribute(submissionToken) %>"/>

                    <jsp:include page="add-form-personal.jsp"/>
                    <jsp:include page="add-form-clinical.jsp"/>

            </div><%-- /.card-body — form closes inside add-form-clinical.jsp --%>
        </div><%-- /.card --%>
        <%@ include file="record-labels.jspf" %>
    </main>

    <script src="${pageContext.request.contextPath}/js/demographic/registration-calendar.js" integrity="sha384-S8WTsLdUJTaySv/5GZqdAldjfm39X+DtSPRseS71vT47YOZQWAQMv4O3nRwIb55B"
                data-private-consent="${requestScope.privateConsentEnabled}"></script>
    <script src="<%= request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" integrity="sha384-S6UozSaJNgQ3D6xkw7/BaHA8K8HtFnBVZZTHl7/szX4B0hR+NL+oxT2aUWIHRvWY"></script>
    </body>
</html>
