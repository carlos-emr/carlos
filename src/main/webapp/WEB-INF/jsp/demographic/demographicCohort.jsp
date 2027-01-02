<%--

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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographiccohort.currentpatientset"/></title>
    <carlos:stylesheet href="/css/demographic/cohort.css"/>
</head>
<body>
<div class="demographicSection">
    <c:if test="${savedSet != null}">
        <p class="carlos-cohort-saved"><fmt:message key="demographic.demographiccohort.saved"/>
            ${carlos:forHtmlContent(savedPatient.firstName)} ${carlos:forHtmlContent(savedPatient.lastName)}
            <fmt:message key="demographic.demographiccohort.to"/> ${carlos:forHtmlContent(savedSet)}</p>
    </c:if>
    <h3><fmt:message key="demographic.demographiccohort.currentpatientset"/></h3>
    <ul>
        <c:forEach var="set" items="${currentSets}">
            <li>${carlos:forHtmlContent(set)}</li>
        </c:forEach>
    </ul>
    <h3><fmt:message key="demographic.demographiccohort.addtopatientset"/></h3>
    <form method="post" action="${pageContext.request.contextPath}/demographic/DemographicCohortAddPatient">
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(demographicNo)}">
        <ul>
            <c:forEach var="set" items="${setNames}">
                <li><button type="submit" name="setName" value="${carlos:forHtmlAttribute(set)}">${carlos:forHtmlContent(set)}</button></li>
            </c:forEach>
        </ul>
    </form>
    <br>
    <form method="post" action="${pageContext.request.contextPath}/demographic/DemographicCohortAddPatient">
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(demographicNo)}">
        <h3><fmt:message key="demographic.demographiccohort.newpatientset"/></h3>
        <input type="text" name="setName" maxlength="20">&nbsp;<input type="submit"
                                                       value="<fmt:message key="demographic.demographiccohort.save"/>">
    </form>
</div>
</body>
</html>
