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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="demographic.demographicswipe.confirmReplace" var="replaceMessage"/>
<fmt:message key="demographic.demographicswipe.cannotApply" var="cannotApply"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <%@ include file="record-policy.jspf" %>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title><fmt:message key="demographic.demographicswipe.title"/></title>
    <carlos:stylesheet href="/web.css"/>
    <carlos:stylesheet href="/css/demographic/swipe-card.css"/>
    <carlos:script src="/js/demographic/card-confirm.js"
                   data-cannot-apply="${cannotApply}"
                   data-replace-message="${replaceMessage}"/>
</head>
<body>
<main>
<span hidden id="card-year"><fmt:message key="global.year"/></span>
<span hidden id="card-month"><fmt:message key="admin.jobs.month"/></span>
<span hidden id="card-day"><fmt:message key="global.day"/></span>
<h1><fmt:message key="demographic.demographicswipe.heading"/></h1>

<div class="card-fields">
    <div><b><fmt:message key="demographic.demographicswipe.validationResult"/> </b></div>
    <div id="card-validation-result">
        <c:choose>
            <c:when test="${not card.checked}">
                <fmt:message key="demographic.healthCard.notChecked"/>
                <c:if test="${card.hasEbsFault}">
                    <br><fmt:message key="demographic.healthCard.notCheckedReason"/>
                    <carlos:encode value="${card.ebsFaultDescription}" context="html"/>
                    (<carlos:encode value="${card.ebsFaultCode}" context="html"/>)
                </c:if>
            </c:when>
            <c:when test="${card.localCardCheck and card.valid}">
                <fmt:message key="demographic.demographicswipe.validFormat"/>
            </c:when>
            <c:when test="${card.localCardCheck}">
                <fmt:message key="demographic.demographicswipe.invalidFormat"/>
            </c:when>
            <c:when test="${not empty card.responseDescription}">
                <carlos:encode value="${card.responseDescription}" context="html"/>
            </c:when>
            <c:otherwise><fmt:message key="demographic.demographicswipe.noDescription"/></c:otherwise>
        </c:choose>
    </div>
    <c:if test="${card.checked}">
    <div><b><fmt:message key="demographic.demographicswipe.responseAction"/> </b></div>
    <div>(<carlos:encode value="${card.responseCode}" context="html"/>) <carlos:encode value="${card.responseAction}" context="html"/></div>
    </c:if>
    <div><b id="card-last_name"><fmt:message key="demographic.demographicswipe.lastName"/> </b></div>
    <div><input type="text" readonly name="last_name" aria-labelledby="card-last_name"
                value="${carlos:forHtmlAttribute(card.lastName)}"></div>
    <div><b id="card-first_name"><fmt:message key="demographic.demographicswipe.firstName"/> </b></div>
    <div><input type="text" readonly name="first_name" aria-labelledby="card-first_name"
                value="${carlos:forHtmlAttribute(card.firstName)}"></div>
    <div><b id="card-dob"><fmt:message key="demographic.demographiceditdemographic.formDOB"/></b>(yyyy-mm-dd)<b>:</b>
    </div>
    <div>
        <div class="card-date"><input type="text" readonly name="year_of_birth" aria-labelledby="card-dob card-year"
                                      value="${carlos:forHtmlAttribute(card.dobYear)}" size="4" maxlength="4">
        -
        <input type="text" readonly name="month_of_birth" aria-labelledby="card-dob card-month"
               value="${carlos:forHtmlAttribute(card.dobMonth)}" size="2" maxlength="2">
        -
        <input type="text" readonly name="date_of_birth" aria-labelledby="card-dob card-day"
               value="${carlos:forHtmlAttribute(card.dobDate)}" size="2" maxlength="2"></div>
    </div>
    <div><label for="sex"><b><fmt:message key="demographic.patient.context.sex"/></b></label></div>
    <div><input type="text" readonly id="sex" name="sex" value="${carlos:forHtmlAttribute(card.gender)}">
    </div>
    <div><label for="hin"><b><fmt:message key="demographic.demographicswipe.hin"/> </b></label></div>
    <div><input type="text" readonly id="hin" name="hin" value="${carlos:forHtmlAttribute(card.healthNumber)}"></div>
    <div><b id="card-ver"><fmt:message key="demographic.demographiceditdemographic.formVer"/></b></div>
    <div><input type="text" readonly name="ver" aria-labelledby="card-ver"
                value="${carlos:forHtmlAttribute(card.cardVersion)}"></div>
    <div><b id="card-eff_date"><fmt:message key="demographic.demographicswipe.effDate"/></b></div>
    <div>
        <div class="card-date"><input type="text" readonly name="eff_date_year" aria-labelledby="card-eff_date card-year"
                                      value="${carlos:forHtmlAttribute(card.effYear)}" size="4" maxlength="4">
        -
        <input type="text" readonly name="eff_date_month" aria-labelledby="card-eff_date card-month"
               value="${carlos:forHtmlAttribute(card.effMonth)}" size="2" maxlength="2">
        -
        <input type="text" readonly name="eff_date_date" aria-labelledby="card-eff_date card-day"
               value="${carlos:forHtmlAttribute(card.effDate)}" size="2" maxlength="2"></div>
    </div>
    <div><b id="card-end_date"><fmt:message key="demographic.demographicswipe.renewDate"/></b></div>
    <div>
        <div class="card-date"><input type="text" readonly name="end_date_year" aria-labelledby="card-end_date card-year"
                                      value="${carlos:forHtmlAttribute(card.endYear)}" size="4" maxlength="4">
        -
        <input type="text" readonly name="end_date_month" aria-labelledby="card-end_date card-month"
               value="${carlos:forHtmlAttribute(card.endMonth)}" size="2" maxlength="2">
        -
        <input type="text" readonly name="end_date_date" aria-labelledby="card-end_date card-day"
               value="${carlos:forHtmlAttribute(card.endDate)}" size="2" maxlength="2"></div>
    </div>
</div>
<form><input type="button" name="Button1" value="<fmt:message key='demographic.demographicswipe.confirm'/>"
             data-confirm-card><input
        type="button" name="Button" value="<fmt:message key='demographic.demographicswipe.cancel'/>" data-record-click="close">
</form>
</main>
</body>
</html>
