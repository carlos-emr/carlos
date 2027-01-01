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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:message key="demographic.add.msgEnrolledToRequired" var="msgEnrolledToRequired"/>
<fmt:message key="demographic.add.msgRosterDateRequired" var="msgRosterDateRequired"/>
<fmt:message key="demographic.add.promptNewStatus" var="promptNewStatus"/>
<fmt:message key="demographic.add.msgInvalidEntry" var="msgInvalidEntry"/>
<fmt:message key="demographic.add.msgInvalidDOB" var="msgInvalidDOB"/>
<fmt:message key="demographic.add.msgInvalidDOBDate" var="msgInvalidDOBDate"/>
<fmt:message key="demographic.add.msgInvalidHIN" var="msgInvalidHIN"/>
<fmt:message key="demographic.demographiceditdemographic.msgWrongDate" var="msgWrongDate"/>
<fmt:message key="demographic.add.msgSexRequired" var="msgSexRequired"/>
<fmt:message key="demographic.demographiceditdemographic.msgNameRequired" var="msgNameRequired"/>
<fmt:message key="demographic.add.duplicateCheckUnavailable" var="msgDuplicateUnavailable"/>
<fmt:message key="demographic.add.msgInvalidPostalCode" var="msgInvalidPostalCode"/>
<fmt:message key="demographic.add.confirmDuplicatePatient" var="confirmDuplicatePatient"/>
<fmt:message key="demographic.add.confirmClearConsent" var="confirmClearConsent"/>
<fmt:message key="demographic.search.msgWrongDOB" var="msgWrongDOB"/>
<fmt:message key="demographic.demographicaddrecordhtm.msgMissingFields" var="msgMissingFields"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <%@ include file="record-policy.jspf" %>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><fmt:message key="demographic.demographicaddrecordhtm.title"/></title>

        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/share/css/searchBox.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/demographic/master-record-forms.css"/>
        <carlos:stylesheet href="/css/demographic/add-form.css"/>

        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js" integrity="sha384-UF6B4k1UGlk8lsiB98KivljFOtNXVgFk6TeGm+gid9FgfLrOANorfovo4HENmXoX"></script>
        <script src="${pageContext.request.contextPath}/js/demographic/registration-jquery.js" integrity="sha384-6j5osSCgcaCyfekf/224AGyKQd6L001nMuOICtir8FkklodJQBu0ncLylQ3GAgpe"></script>

        <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar.js" integrity="sha384-60uRzsSJmOa61IeRhpvfrK4aurAGKFw9gbvkgzOdWr1BhqmRYkELNs0khcLeq+UR"></script>

        <%@ include file="record-calendar-language.jspf" %>

        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js" integrity="sha384-v81FyBA/7l9xgcWA7+1iGuDXPvNlSd9J9JwMsKwXZCw7L5bP2YVB4qfSKJkCAEb0"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/check_hin.js" integrity="sha384-UK2gkt/XKuab4squS7DSA4CFubV0f/2rlZkPPfKEuRGxUwgoav4K5zY9d2FfEipy"></script>

        <%@ include file="/WEB-INF/jspf/demographic-field-length-limits.jspf" %>
        <script src="${pageContext.request.contextPath}/js/demographic/record-inputs.js" integrity="sha384-aF3G4u4qLe4iYA/GN1zQbsVb+mgAuiQuR9mhAJcXMHOAyDQ1RbXoN18VroVoShOm"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/province-lists.js" integrity="sha384-S1tgbj24/rvMA90OI1r169aSJH2LrH4KwBRQpwT7MgYseLxAduF+VwD7e0Es2/8Z"
                data-context-path="${pageContext.request.contextPath}"></script>
        <script src="${pageContext.request.contextPath}/js/demographic/registration.js" integrity="sha384-b0q+GX1l6YkpkbqzYwvnK1vLVhkaimuXZxMuYDN2mWFBGCQz5saTTlW+vyRsKImK"
                data-validate-postal="${recordScripts.validatePostal ? 'true' : 'false'}"
                data-iso-enabled="${recordScripts.isoEnabled ? 'true' : 'false'}"
                data-msg-enrolled-to-required="${carlos:forHtmlAttribute(msgEnrolledToRequired)}"
                data-msg-roster-date-required="${carlos:forHtmlAttribute(msgRosterDateRequired)}"
                data-prompt-new-status="${carlos:forHtmlAttribute(promptNewStatus)}"
                data-msg-invalid-entry="${carlos:forHtmlAttribute(msgInvalidEntry)}"
                data-msg-invalid-d-o-b="${carlos:forHtmlAttribute(msgInvalidDOB)}"
                data-msg-invalid-d-o-b-date="${carlos:forHtmlAttribute(msgInvalidDOBDate)}"
                data-msg-invalid-h-i-n="${carlos:forHtmlAttribute(msgInvalidHIN)}"
                data-msg-wrong-date="${carlos:forHtmlAttribute(msgWrongDate)}"
                data-msg-sex-required="${carlos:forHtmlAttribute(msgSexRequired)}"
                data-msg-name-required="${carlos:forHtmlAttribute(msgNameRequired)}"
                data-msg-duplicate-unavailable="${carlos:forHtmlAttribute(msgDuplicateUnavailable)}"
                data-msg-invalid-postal-code="${carlos:forHtmlAttribute(msgInvalidPostalCode)}"
                data-confirm-duplicate-patient="${carlos:forHtmlAttribute(confirmDuplicatePatient)}"
                data-confirm-clear-consent="${carlos:forHtmlAttribute(confirmClearConsent)}"
                data-msg-wrong-d-o-b="${carlos:forHtmlAttribute(msgWrongDOB)}"
                data-msg-missing-fields="${carlos:forHtmlAttribute(msgMissingFields)}"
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
                    <c:if test="${addPage.canSearch}">
                        <jsp:include page="/demographic/ViewZdemographicFullTitleSearch"/>
                    </c:if>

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
                                    <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(hinDuplicateDemo.demographicNo)}"
                                       target="_blank" rel="noopener"><carlos:encode value="${hinDuplicateDemo.lastName}"/>, <carlos:encode value="${hinDuplicateDemo.firstName}"/></a>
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

                    <form method="post" id="adddemographic" name="adddemographic" action="${pageContext.request.contextPath}/demographic/DemographicAddRecord" novalidate class="needs-validation" data-record-submit="a-submit" autocomplete="off">
                        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                        <%-- One patient per rendering (issue #4225): a reload of the result page or a repeated
                             Add Record ends as the first registration did instead of adding the patient twice. --%>
                        <input type="hidden" name="homePhoneBinding" value="${carlos:forHtmlAttribute(addPage.homePhoneBinding)}"/>
                        <input type="hidden" name="${carlos:forHtmlAttribute(addPage.submissionTokenParam)}"
                               value="${carlos:forHtmlAttribute(addPage.submissionToken)}"/>

                        <jsp:include page="add-form-personal.jsp"/>
                        <jsp:include page="add-form-clinical.jsp"/>

                </div><%-- /.card-body — form closes inside add-form-clinical.jsp --%>
            </div><%-- /.card --%>
            <%@ include file="record-labels.jspf" %>
        </main>

        <script src="${pageContext.request.contextPath}/js/demographic/registration-calendar.js" integrity="sha384-S8WTsLdUJTaySv/5GZqdAldjfm39X+DtSPRseS71vT47YOZQWAQMv4O3nRwIb55B"
                data-private-consent="${requestScope.privateConsentEnabled ? 'true' : 'false'}"></script>
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" integrity="sha384-S6UozSaJNgQ3D6xkw7/BaHA8K8HtFnBVZZTHl7/szX4B0hR+NL+oxT2aUWIHRvWY"></script>
    </body>
</html>
