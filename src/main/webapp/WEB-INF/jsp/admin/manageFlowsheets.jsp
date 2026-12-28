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
<%--
    Purpose: administer system and uploaded measurement flowsheet definitions.
    Features: list definitions and their triggers, enable/disable and download definitions,
    and display escaped upload errors once before removing the session flash message.
    Access: ManageFlowsheets2Action is the only route here. It admits read on _admin, _admin.misc
    or _admin.flowsheet, checked one object at a time, and publishes its write decision as the
    flowsheetWriteAccess request attribute (issue #4623). Read opens the list with the Edit link
    of the clinic's own definitions; the enable/disable links and the custom flowsheet upload are rendered only when the
    attribute is true. A request that arrives without the attribute is refused.
    Parameters: this listing takes no query parameters; its action form submits method/name
    to ManageFlowsheets. The optional session flashError supplies upload feedback.
    @since 2026-07-07
--%>
<!DOCTYPE html>

<%
    // The action's decision is the only one made here. A second, combined oscarSec tag
    // over the three objects would disagree with it: the tag keeps ONE privilege per role across the
    // objects it names, so a role's _admin.misc "o" row can mask its _admin.flowsheet "r" and bounce a
    // reader the action admitted. Reaching the page without that decision is refused.
    Object flowsheetWriteAccess = request.getAttribute("flowsheetWriteAccess");
    if (!(flowsheetWriteAccess instanceof Boolean)) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.misc&type=_admin.flowsheet");
        return;
    }
    boolean canModify = (Boolean) flowsheetWriteAccess;
%>

<%@ page import="java.util.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Flowsheet" %>


<%-- Enable/disable mutations are handled by ManageFlowsheets2Action (PRG pattern). --%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="admin.manageFlowsheets.title"/></title>

        <link href="<%=request.getContextPath()%>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link rel="stylesheet" href="<%=request.getContextPath() %>/library/jquery/jquery-ui.structure-1.14.2.min.css">
        <link rel="stylesheet" href="<%=request.getContextPath() %>/library/jquery/jquery-ui.theme-1.14.2.min.css">
<script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath()%>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

<script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
<script src="<%=request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.js"></script>


        <script src="<%=request.getContextPath()%>/share/javascript/Oscar.js"></script>

		<% if (canModify) { %>
		<script>
			/** Submits a flowsheet action via the hidden #flowsheetActionForm. */
			function submitFlowsheetAction(method, name) {
				var form = document.getElementById('flowsheetActionForm');
				form.elements['method'].value = method;
				form.elements['name'].value = name;
				form.submit();
			}
		</script>
		<% } %>

	<style>
		table {
			table-layout: fixed;
		}
		table td {
			word-wrap: break-word;
		}
	</style>

    </head>

    <body>
    <c:if test="${not empty sessionScope.flashError}">
        <div class="alert alert-danger" role="alert"><carlos:encode value="${sessionScope.flashError}" context="html"/></div>
        <c:remove var="flashError" scope="session"/>
    </c:if>

<% if (canModify) { %>
<form id="flowsheetActionForm" method="post" action="${pageContext.request.contextPath}/admin/ManageFlowsheets" style="display:none;">
	<input type="hidden" name="method" value=""/>
	<input type="hidden" name="name" value=""/>
</form>
<% } %>

<div class="container-fluid">
<div class="navbar" id="demoHeader"><div class="container-fluid">
	<a class="navbar-brand" href="javascript:void(0)"><fmt:message key="admin.manageFlowsheets.brand"/></a>
</div></div>

			<table class="table table-striped table-sm table-hover">
        <thead>
        <tr>
            <td><b><fmt:message key="admin.manageFlowsheets.table.name"/></b></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.universal"/></B></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.dxTriggers"/></B></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.programTriggers"/></B></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.type"/></b></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.enabled"/></b></td>
            <td><b><fmt:message key="admin.manageFlowsheets.table.actions"/></b></td>
        </tr>
        </thead>
        <tbody>
        <%
            Hashtable<String, String> systemFlowsheets = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetDisplayNames();
            List<MeasurementFlowSheet> flowSheets = new ArrayList<>();
            for (String name : systemFlowsheets.keySet()) {
                flowSheets.add(MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(name));
            }
            // Those made for one patient or provider are switched on and off here too, but the
            // editor for the whole clinic cannot open them.
            List<MeasurementFlowSheet> scopedFlowSheets = MeasurementTemplateFlowSheetConfig.getInstance().getAllScopedFlowsheets();
            flowSheets.addAll(scopedFlowSheets);
            for (MeasurementFlowSheet flowSheet : flowSheets) {
                boolean scoped = scopedFlowSheets.contains(flowSheet);

                //load from db to know if it's enabled or not.
                Flowsheet fs = MeasurementTemplateFlowSheetConfig.getInstance().getFlowsheetSettings().get(flowSheet.getName());
                boolean enabled = true;
                if (fs != null) {
                    enabled = fs.isEnabled();
                }
                String type = "System";
                if (fs != null) {
                    type = (fs.isExternal()) ? "System" : "Custom";
                }
                if (scoped || flowSheet.isUploadedDefinition()) {
                    type = "Custom";
                }

                // The Health Tracker's backing flowsheet is intentionally empty and is
                // curated per provider/patient from the tracker page itself, so it is not
                // something to enable, disable or edit clinic-wide from here. Its visibility
                // is governed by the health_tracker property instead.
                if ("tracker".equals(flowSheet.getName())) {
                    continue;
                }
        %>

						<tr>
							<td><carlos:encode value='<%= flowSheet.getDisplayName() %>' context="html"/></td>
							<td><%=flowSheet.isUniversal() %></td>
							<td><carlos:encode value='<%= flowSheet.getDxTriggersString() %>' context="html"/></td>
							<td><carlos:encode value='<%= flowSheet.getProgramTriggersString() %>' context="html"/></td>
							<td><carlos:encode value='<%= type %>' context="html"/></td>
							<td><%=enabled%></td>
							<td>
								<% if (!scoped) { %>
								<a href="<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=<carlos:encode value='<%= flowSheet.getName() %>' context="uriComponent"/>&displayName=<carlos:encode value='<%= flowSheet.getDisplayName() %>' context="uriComponent"/>"><fmt:message key="admin.manageFlowsheets.edit"/></a>&nbsp;
								<% } %>
								<% if (canModify) { %>
									<%if(enabled) { %>
										<a href="javascript:void(0);" onclick="submitFlowsheetAction('disable','<carlos:encode value='<%= flowSheet.getName() %>' context="javaScriptAttribute"/>');"><fmt:message key="admin.manageFlowsheets.disable"/></a>
									<% } else { %>
										<a href="javascript:void(0);" onclick="submitFlowsheetAction('enable','<carlos:encode value='<%= flowSheet.getName() %>' context="javaScriptAttribute"/>');"><fmt:message key="admin.manageFlowsheets.enable"/></a>
									<% } %>
								<% } %>
							</td>
						</tr>
					<%
				}
			%>
            </tbody>
			</table>

		<% if (canModify) { %>
		<div class="card">
			<div class="card-header">
				<h4><fmt:message key="admin.manageFlowsheets.uploadCustom"/></h4>
			</div>
		<div class="card-body">
			<form enctype="multipart/form-data" method="POST" action="${pageContext.request.contextPath}/admin/ManageFlowsheetsUpload">
        <input type="file" name="flowsheet_file">
				<span title="<fmt:message key="global.uploadWarningBody"/>" style="vertical-align:middle;cursor:pointer"><img alt="alert" src="<%=request.getContextPath()%>/images/icon_alertsml.gif"/></span>
        <input type="submit" value="<fmt:message key='admin.manageFlowsheets.upload'/>" class="btn btn-primary">
    </form>
		</div>
		</div>
		<% } %>
</div>
</html>
