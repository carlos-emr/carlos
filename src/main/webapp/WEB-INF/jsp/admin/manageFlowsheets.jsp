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
    and name what went wrong with a change or an upload.
    Access: whoever may read opens the list, with the Edit link of the clinic's own definitions; the buttons and the
    upload are only there for a user who may change flowsheets (mayChange, issue #4623).
    Data: flowsheets (ManagedFlowsheetLoader), mayChange and actionErrors from ManageFlowsheetsController.
    @since 2026-07-07
--%>
<!DOCTYPE html>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>



<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="admin.manageFlowsheets.title"/></title>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link rel="stylesheet" href="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.css">
<script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

<script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
<script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>


        <script src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>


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
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" cssClass="mb-0"/></div>
    </c:if>

<c:if test="${mayChange}">
<form id="flowsheetActionForm" method="post" action="${pageContext.request.contextPath}/admin/ManageFlowsheetsEnable" style="display:none;"></form>
</c:if>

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
        <c:forEach items="${flowsheets}" var="sheet">
						<tr>
							<td><carlos:encode value="${sheet.displayName}" context="html"/></td>
							<td>${sheet.universal}</td>
							<td><carlos:encode value="${sheet.diagnosisTriggers}" context="html"/></td>
							<td><carlos:encode value="${sheet.programTriggers}" context="html"/></td>
							<td>${sheet.custom ? 'Custom' : 'System'}</td>
							<td>${sheet.enabled}</td>
							<td>
								<c:if test="${sheet.clinicWide}">
								<a href="${pageContext.request.contextPath}/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet=${carlos:forUriComponent(sheet.name)}&displayName=${carlos:forUriComponent(sheet.displayName)}"><fmt:message key="admin.manageFlowsheets.edit"/></a>&nbsp;
								</c:if>
								<c:if test="${mayChange}">
									<button type="submit" form="flowsheetActionForm" class="btn btn-link p-0 align-baseline" name="name" value="${carlos:forHtmlAttribute(sheet.name)}"
										formaction="${pageContext.request.contextPath}/admin/ManageFlowsheets${sheet.enabled ? 'Disable' : 'Enable'}"><fmt:message key="admin.manageFlowsheets.${sheet.enabled ? 'disable' : 'enable'}"/></button>
								</c:if>
							</td>
						</tr>
        </c:forEach>
            </tbody>
			</table>

		<c:if test="${mayChange}">
		<div class="card">
			<div class="card-header">
				<h4><fmt:message key="admin.manageFlowsheets.uploadCustom"/></h4>
			</div>
		<div class="card-body">
			<form enctype="multipart/form-data" method="POST" action="${pageContext.request.contextPath}/admin/ManageFlowsheetsUpload">
        <input type="file" name="flowsheet_file">
				<span title="<fmt:message key="global.uploadWarningBody"/>" style="vertical-align:middle;cursor:pointer"><img alt="alert" src="${pageContext.request.contextPath}/images/icon_alertsml.gif"/></span>
        <input type="submit" value="<fmt:message key='admin.manageFlowsheets.upload'/>" class="btn btn-primary">
    </form>
		</div>
		</div>
		</c:if>
</div>
</html>
