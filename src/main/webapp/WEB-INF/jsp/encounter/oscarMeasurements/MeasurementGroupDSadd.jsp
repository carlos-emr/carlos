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
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/> - <carlos:encode value="${page.groupName}" context="html"/></title>
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
</head>

<body>
<div class="container">

    <h3><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/> - Add Decision Support to <em
            class="text-info"><carlos:encode value="${page.groupName}" context="html"/></em> Group</h3>
    <p><em>The following listed decision support files are available for both the flowsheets and the Health
        Tracker. Make a selection and press "add" to make that decision support available on the
        <strong><carlos:encode value="${page.groupName}" context="html"/></strong> measurement group.</em></p>

    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/MeasurementGroupDecisionSupportAdd"
          method="post" name="formAdd">
        <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(page.groupName)}">
        <select name="htmlName" aria-label="Select Decision Support">
            <option value="-1">Select Decision Support</option>
            <c:forEach var="option" items="${page.decisionSupports}">
                <option value="${carlos:forHtmlAttribute(option.fileName)}"><carlos:encode value="${option.displayName}"/></option>
            </c:forEach>
        </select>

        <button type="submit" class="btn btn-primary" style="margin-top:-10px">Add</button>
        <a href="${pageContext.request.contextPath}/encounter/oscarMeasurements/SetupGroupList"
           class="btn btn-secondary" style="margin-top:-10px">Cancel</a>
    </form>

</div>
</body>
</html>
