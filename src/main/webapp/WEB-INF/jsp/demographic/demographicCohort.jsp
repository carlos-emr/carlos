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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_demographic" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographiccohort.currentpatientset"/></title>
    <style type="text/css">
        a:hover {
            font-weight: bold;
        }

        div.demographicSection {
        / / width: 49 %;
            width: 100%;
            margin-top: 2px;
            margin-left: 3px;
            border-top: 1px solid #ccccff;
            border-bottom: 1px solid #ccccff;
            border-left: 1px solid #ccccff;
            border-right: 1px solid #ccccff;
            float: left;
        }

        div.demographicSection h3 {
            background-color: #ccccff;
            font-size: 8pt;
            font-variant: small-caps;
            font: bold;
            margin-top: 0px;
            padding-top: 0px;
            margin-bottom: 0px;
            padding-bottom: 0px;
        }

        div.demographicSection ul {

            list-style: none;
            list-style-type: circle;
            list-style-position: inside;
            padding-left: 1px;
            margin-left: 1px;
            margin-top: 0px;
            padding-top: 1px;
            margin-bottom: 0px;
            padding-bottom: 0px;
            background-color: #EEEEFF;
        }


        div.demographicSection li {
            padding-right: 15px;
            white-space: nowrap;
        }
    </style>
</head>
<body>
<div class="demographicSection">
    <c:if test="${savedSet != null}">
        <p style="font-size:small; font-variant:small-caps"><fmt:message key="demographic.demographiccohort.saved"/>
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
