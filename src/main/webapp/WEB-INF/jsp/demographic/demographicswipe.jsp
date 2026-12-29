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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_demographic" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@page import="io.github.carlos_emr.carlos.integration.mchcv.HCMagneticStripe" %>
<%@page import="io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult" %>

<!doctype html>
<html lang="${pageContext.request.locale.language}">
<head>
        <%@ include file="record-policy.jspf" %>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
    <title><fmt:message key="demographic.demographicswipe.title"/></title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css"/>
    <fmt:message key="demographic.demographicswipe.confirmReplace" var="replaceMessage"/>
    <fmt:message key="demographic.demographicswipe.cannotApply" var="cannotApply"/>
    <script src="${pageContext.request.contextPath}/js/demographic/card-confirm.js" integrity="sha384-4ps0RhexwtPh2KJWHRipXs4MrLB70MtCGByGcqeA86nfztzrAvOPGQQVuJs2JFbb"
                data-cannot-apply="${carlos:forHtmlAttribute(cannotApply)}"
                data-replace-message="${carlos:forHtmlAttribute(replaceMessage)}"></script>
    <style>
        body { margin: 0; color: #172b45; font: 14px/1.4 Arial, sans-serif; }
        h1 { margin: 0; padding: .35rem .6rem; font-size: 1rem; color: white; background: #003399; }
        .card-fields { display: grid; grid-template-columns: auto minmax(0, 1fr) auto minmax(0, 1fr);
            align-items: center; gap: .3rem .45rem; padding: .5rem; background: #eeeeff; }
        .card-fields div { overflow-wrap: anywhere; }
        .card-fields input { box-sizing: border-box; width: 100%; padding: .2rem; }
        .card-date { display: flex; align-items: center; gap: .2rem; }
        .card-date input { flex: 1; min-width: 0; }
        .card-date input:first-child { flex-grow: 2; }
        form { display: flex; flex-wrap: wrap; gap: .5rem; padding: .5rem; }
        form input { min-height: 2rem; max-width: 100%; }
        @media (max-width: 720px) { .card-fields { grid-template-columns: minmax(0, 38%) minmax(0, 1fr); } }
    </style>
</head>


<body>
<main>
<span hidden id="card-year"><fmt:message key="global.year"/></span>
<span hidden id="card-month"><fmt:message key="admin.jobs.month"/></span>
<span hidden id="card-day"><fmt:message key="global.day"/></span>
<h1><fmt:message key="demographic.demographicswipe.heading"/></h1>
<%
        HCMagneticStripe hcMagneticStripe = (HCMagneticStripe) request.getAttribute("hcMagneticStripe");
        HCValidationResult validationResult = (HCValidationResult) request.getAttribute("validationResult");

        String responseCode = validationResult.getResponseCode();
        String responseDescription = validationResult.getResponseDescription();
        String responseAction = validationResult.getResponseAction();

        String firstName = validationResult.getFirstName();
        if (firstName == null) {
            firstName = hcMagneticStripe.getFirstName();
        }
        if (firstName != null) {
            firstName = firstName.toUpperCase();
        }

        String lastName = validationResult.getLastName();
        if (lastName == null) {
            lastName = hcMagneticStripe.getLastName();
        }
        if (lastName != null) {
            lastName = lastName.toUpperCase();
        }

        String birthDate = validationResult.getBirthDate();
        if (birthDate == null) {
            birthDate = hcMagneticStripe.getBirthDate();
        }

        String dobyear = birthDate.substring(0, 4);
        String dobmonth = birthDate.substring(4, 6);
        String dobdate = birthDate.substring(6, 8);

        String expiryDate = validationResult.getExpiryDate();
        if (expiryDate == null) {
            expiryDate = hcMagneticStripe.getExpiryDate();
        }

        String endyear = expiryDate.substring(0, 4);
        String endmonth = expiryDate.substring(4, 6);
        String enddate = expiryDate.substring(6, 8);

        String issueDate = validationResult.getIssueDate();
        if (issueDate == null) {
            issueDate = hcMagneticStripe.getIssueDate();
        }
        String effyear = issueDate.substring(0, 4);
        String effmonth = issueDate.substring(4, 6);
        String effdate = issueDate.substring(6, 8);

        String gender = validationResult.getGender();
        if (gender == null) {
            gender = hcMagneticStripe.getSex();
        }

        String healthNumber = hcMagneticStripe.getHealthNumber();
        String cardVersion = hcMagneticStripe.getCardVersion() != null
                ? hcMagneticStripe.getCardVersion().toUpperCase()
                : "";
    %>

    <div class="card-fields">
    <div><b><fmt:message key="demographic.demographicswipe.validationResult"/> </b></div>
    <div id="card-validation-result">
        <c:choose>
            <c:when test="${not requestScope.validationResult.checked}">
                <fmt:message key="demographic.healthCard.notChecked"/>
                <c:if test="${not empty requestScope.validationResult.ebsFault}">
                    <br><fmt:message key="demographic.healthCard.notCheckedReason"/>
                    <carlos:encode value="${requestScope.validationResult.ebsFaultDescription}" context="html"/>
                    (<carlos:encode value="${requestScope.validationResult.ebsFaultCode}" context="html"/>)
                </c:if>
            </c:when>
            <c:when test="${requestScope.localCardCheck and requestScope.validationResult.valid}">
                <fmt:message key="demographic.demographicswipe.validFormat"/>
            </c:when>
            <c:when test="${requestScope.localCardCheck}">
                <fmt:message key="demographic.demographicswipe.invalidFormat"/>
            </c:when>
            <c:when test="${not empty requestScope.validationResult.responseDescription}">
                <carlos:encode value='<%= responseDescription %>' context="html"/>
            </c:when>
            <c:otherwise><fmt:message key="demographic.demographicswipe.noDescription"/></c:otherwise>
        </c:choose>
    </div>
    <c:if test="${requestScope.validationResult.checked}">
    <div><b><fmt:message key="demographic.demographicswipe.responseAction"/> </b></div>
    <div>(<carlos:encode value='<%= responseCode %>' context="html"/>) <carlos:encode value='<%= responseAction %>' context="html"/></div>
    </c:if>
    <div><b id="card-last_name"><fmt:message key="demographic.demographicswipe.lastName"/> </b></div>
    <div><input type="text" readonly name="last_name" aria-labelledby="card-last_name"
    value="<carlos:encode value='<%= lastName %>' context="htmlAttribute"/>"></div>
    <div><b id="card-first_name"><fmt:message key="demographic.demographicswipe.firstName"/> </b></div>
    <div><input type="text" readonly name="first_name" aria-labelledby="card-first_name"
    value="<carlos:encode value='<%= firstName %>' context="htmlAttribute"/>"></div>
    <div><b id="card-dob"><fmt:message key="demographic.demographiceditdemographic.formDOB"/></b>(yyyy-mm-dd)<b>:</b>
    </div>
    <div>
        <div class="card-date"><input type="text" readonly name="year_of_birth" aria-labelledby="card-dob card-year"
        value="<carlos:encode value='<%= dobyear %>' context="htmlAttribute"/>" size="4" maxlength="4">
        -
        <input type="text" readonly name="month_of_birth" aria-labelledby="card-dob card-month"
        value="<carlos:encode value='<%= dobmonth %>' context="htmlAttribute"/>" size="2" maxlength="2">
        -
        <input type="text" readonly name="date_of_birth" aria-labelledby="card-dob card-day"
    value="<carlos:encode value='<%= dobdate %>' context="htmlAttribute"/>" size="2" maxlength="2"></div>
    </div>
    <div><label for="sex"><b><fmt:message key="demographic.patient.context.sex"/></b></label></div>
    <div><input type="text" readonly id="sex" name="sex" value="<carlos:encode value='<%= gender %>' context="htmlAttribute"/>">
    </div>
    <div><label for="hin"><b><fmt:message key="demographic.demographicswipe.hin"/> </b></label></div>
    <div><input type="text" readonly id="hin" name="hin" value="<carlos:encode value='<%= healthNumber %>' context="htmlAttribute"/>"></div>
    <div><b id="card-ver"><fmt:message key="demographic.demographiceditdemographic.formVer"/></b></div>
    <div><input type="text" readonly name="ver" aria-labelledby="card-ver"
    value="<carlos:encode value='<%= cardVersion %>' context="htmlAttribute"/>"></div>
    <div><b id="card-eff_date"><fmt:message key="demographic.demographicswipe.effDate"/></b></div>
    <div>
        <div class="card-date"><input type="text" readonly name="eff_date_year" aria-labelledby="card-eff_date card-year"
        value="<carlos:encode value='<%= effyear %>' context="htmlAttribute"/>" size="4" maxlength="4">
        -
        <input type="text" readonly name="eff_date_month" aria-labelledby="card-eff_date card-month"
        value="<carlos:encode value='<%= effmonth %>' context="htmlAttribute"/>" size="2" maxlength="2">
        -
        <input type="text" readonly name="eff_date_date" aria-labelledby="card-eff_date card-day"
    value="<carlos:encode value='<%= effdate %>' context="htmlAttribute"/>" size="2" maxlength="2"></div>
    </div>
    <div><b id="card-end_date"><fmt:message key="demographic.demographicswipe.renewDate"/></b></div>
    <div>
        <div class="card-date"><input type="text" readonly name="end_date_year" aria-labelledby="card-end_date card-year"
        value="<carlos:encode value='<%= endyear %>' context="htmlAttribute"/>" size="4" maxlength="4">
        -
        <input type="text" readonly name="end_date_month" aria-labelledby="card-end_date card-month"
        value="<carlos:encode value='<%= endmonth %>' context="htmlAttribute"/>" size="2" maxlength="2">
        -
        <input type="text" readonly name="end_date_date" aria-labelledby="card-end_date card-day"
    value="<carlos:encode value='<%= enddate %>' context="htmlAttribute"/>" size="2" maxlength="2"></div>
    </div>
</div>
<form><input type="button" name="Button1" value="<fmt:message key='demographic.demographicswipe.confirm'/>"
             data-confirm-card><input
        type="button" name="Button" value="<fmt:message key='demographic.demographicswipe.cancel'/>" data-record-click="close">
</form>
</main>
</body>
</html>
