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

<%@page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@taglib uri="jakarta.tags.core" prefix="c" %>
<%@taglib uri="carlos" prefix="carlos" %>
<%@page import="java.util.*, java.util.*" %>
<%@page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao,io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated,io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%
    FlowSheetUserCreatedDao flowSheetUserCreatedDao = (FlowSheetUserCreatedDao) SpringUtils.getBean(FlowSheetUserCreatedDao.class);
    List<FlowSheetUserCreated> flowsheets = flowSheetUserCreatedDao.getAllUserCreatedFlowSheets();
%>
<!DOCTYPE html>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Create New Flowsheet</title>
        <link href="<%=request.getContextPath()%>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
    <script type="text/javascript">
        function checkForm() {
            var displayName = document.getElementById("displayName").value;
            var dxcodeTriggers = document.getElementById("dxcodeTriggers").value;
            var warningColour = document.getElementById("warningColour").value;
            var recommendationColour = document.getElementById("recommendationColour").value;

            if (displayName === "") {
                alert("Display Name can not be blank.");
                document.getElementById("displayName").focus();
                return false;
            }
            if (dxcodeTriggers === "") {
                alert("Dxcode Triggers can not be blank.");
                document.getElementById("dxcodeTriggers").focus();
                return false;
            }
            if (warningColour === "") {
                alert("Warning colour can not be blank.");
                document.getElementById("warningColour").focus();
                return false;
            }
            if (recommendationColour === "") {
                alert("Recommendation Colour can not be blank.");
                document.getElementById("recommendationColour").focus();
                return false;
            }

        }
    </script>
</head>
<body>
    <div class="navbar" id="demoHeader"><div class="container-fluid">
        <a class="navbar-brand" href="javascript:void(0)">New Flowsheet</a>
    </div></div>
<c:choose>
<c:when test="${not empty createdFlowsheetName}">
    <p class="alert alert-success" role="status">Created flowsheet ${carlos:forHtml(createdFlowsheetName)}.</p>
</c:when>
<c:otherwise>
    <c:if test="${not empty errorMessage}">
        <p class="alert alert-danger" role="alert">${carlos:forHtml(errorMessage)}</p>
    </c:if>
<form action="<%= request.getContextPath() %>/encounter/oscarMeasurements/adminFlowsheet/CreateFlowsheet" method="post" onsubmit="return checkForm()">
    <input type="hidden" name="<carlos:encode value='<%= FormSubmissionGuard.PARAMETER %>' context="htmlAttribute"/>"
           value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null) %>' context="htmlAttribute"/>"/>
    <table border="0">
<tr>
    <td><label for="displayName">Name: </label></td>
    <td><input type="text" name="displayName" id="displayName"/></td>
</tr>
<tr>
    <td><label for="dxcodeTriggers">Trigger: </label></td>
    <td><input type="text" name="dxcodeTriggers" id="dxcodeTriggers"/> (eg icd9:250)</td>
</tr>
<tr>
    <td><label for="warningColour">Warning Colour: </label></td>
    <td><input type="text" name="warningColour" id="warningColour"/> (eg red or #E00000)</td>
</tr>
<tr>
    <td><label for="recommendationColour">Recommendation Colour: </label></td>
    <td><input type="text" name="recommendationColour" id="recommendationColour"/> (eg yellow)</td>
</tr>

    </table>
    <input type="submit" name="Submit" value="Create"/>
</form>
</c:otherwise>
</c:choose>
</body>
</html>
