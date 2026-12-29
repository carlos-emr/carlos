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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.measurements" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.measurements");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>




<%@ page import="io.github.carlos_emr.carlos.managers.MeasurementManager" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%
    String groupName = session.getAttribute("groupName").toString();
    String groupId = null;
    String propKey = null;
    String propValue = null;
    String valueDisplay = null;

    MeasurementManager measurementManager = SpringUtils.getBean(MeasurementManager.class);

    if (groupName != null) {

        groupId = measurementManager.findGroupId(groupName);
        propKey = "mgroup.ds.html." + groupId;

    }//if groupName
%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

    <title><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/> - <carlos:encode value='<%= groupName %>' context="html"/>
    </title>
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" media="screen">

</head>

<body>
<div class="container">

    <h3><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/> - Remove Decision Support from
        Group </h3>
    <%
        propValue = MeasurementManager.getPropertyValue(propKey);
        valueDisplay = propValue.substring(0, propValue.lastIndexOf('.'));
    %>


    <form action="<%= request.getContextPath() %>/encounter/oscarMeasurements/MeasurementGroupDecisionSupport" method="post" name="formRemove">
        <%-- The group this page shows: another tab may open a different group in the session before this posts. --%>
        <input type="hidden" name="groupName" value="<carlos:encode value='<%= groupName %>' context="htmlAttribute"/>">
        <input type="hidden" name="property" value="<%=propKey%>">


        <div class="alert alert-warning">
            <h4>Warning!</h4>
            Measurement group <em><strong><carlos:encode value='<%= groupName %>' context="html"/>
        </strong></em> is associated with the <em><strong><%=valueDisplay%>
        </strong></em> decision support. To remove this association please click on the remove button.

            <div style="width:100%;text-align:right;margin-top:10px">
                <button class="btn btn-secondary" onclick="window.close();">Cancel</button>
                <button type="submit" name="remove" class="btn btn-danger">Remove</button>
            </div>

        </div>
    </form>

</div><!-- container -->

<script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
<script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
<script type="text/javascript" src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

</body>
</html>
