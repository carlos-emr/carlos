<%@ taglib uri="carlos" prefix="carlos" %>
<!-- 
/*
* 
* Copyright (c) 2001-2002. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved. *
* This software is published under the GPL GNU General Public License. 
* This program is free software; you can redistribute it and/or 
* modify it under the terms of the GNU General Public License 
* as published by the Free Software Foundation; either version 2 
* of the License, or (at your option) any later version. * 
* This program is distributed in the hope that it will be useful, 
* but WITHOUT ANY WARRANTY; without even the implied warranty of 
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the 
* GNU General Public License for more details. * * You should have received a copy of the GNU General Public License 
* along with this program; if not, write to the Free Software 
* Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. * 
* 
* <OSCAR TEAM>
* 
* This software was written for 
* Centre for Research on Inner City Health, St. Michael's Hospital, 
* Toronto, Ontario, Canada 
*/
 -->
<%@ include file="/taglibs.jsp"%>
<script>
function deleteTeam(id) {
	if(!confirm("Are you sure you want to delete the team entry?")) {
		return;
	}
	document.programManagerForm.elements['team.id'].value=id;
	document.programManagerForm.elements['method'].value='delete_team';
	document.programManagerForm.submit();
}

function editTeam(id) {
	document.programManagerForm.elements['team.id'].value=id;
	document.programManagerForm.elements['method'].value='edit_team';
	document.programManagerForm.submit();
}

function add_team(form) {
	if (form.elements['team.name'].value == '') {
		alert('You must choose a team name');
		return false;
	}
	
	form.elements['team.id'].value = '';
	form.elements['method'].value='save_team';
	form.submit();
}
</script>
<div class="tabs">
<table cellpadding="3" cellspacing="0" border="0">
	<tr>
		<th title="Programs">Team Management</th>
	</tr>
</table>
</div>
<!--  show current staff -->
<c:if test="${not empty teams}">
<table class="carlos-table-spaced simple" id="team" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
<thead><tr>


    <th scope="col"></th>
    <th scope="col"><span data-table-sort>Name</span></th>
    <th scope="col"><span data-table-sort>Staff</span></th>
    <th scope="col"><span data-table-sort>Clients</span></th>
</tr></thead>
<tbody><c:forEach var="team" items="${teams}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">


    <td>
		<a onclick="deleteTeam('${carlos:forJavaScriptAttribute(team.id)}');return false;" href="javascript:void(0);"> Delete </a>
    </td>
    <td data-sort-value="${carlos:forHtmlAttribute(carlos:tableSortValue(team.name))}" data-sort-type="${carlos:tableSortType(team.name)}">${carlos:forHtml(team.name)}</td>
    <td>
		<ul>
			<c:forEach var="provider" items="${team.providers}">
				<li>${carlos:forHtml(provider.provider.formattedName)} (${carlos:forHtml(provider.role.name)})</li>
			</c:forEach>
		</ul>
    </td>
    <td>
		<ul>
			<c:forEach var="admission" items="${team.admissions}">
				<li>${carlos:forHtml(admission.client.formattedName)}</li>
			</c:forEach>
		</ul>
    </td>
</tr></c:forEach></tbody>
</table>
</c:if>
<c:if test="${empty teams}">No teams are currently defined for this program.</c:if>
<br />
<input type="hidden" name="team.id" />
<table width="100%" border="1" cellspacing="2" cellpadding="3">
	<tr class="b">
		<td width="20%"><label for="program-team-name">Name:</label></td>
		<td><input type="text" name="team.name" id="program-team-name" size="50" maxlength="255" value="${carlos:forHtmlAttribute(team.name)}" /></td>
	</tr>
	<tr>
		<td colspan="2">
			<input type="button" value="Save" onclick="add_team(this.form)" />
			<a href="${pageContext.request.contextPath}/PMmodule/ProgramManager?method=edit&amp;id=${carlos:forUriComponent(requestScope.id)}&amp;view.tab=Teams">Cancel</a>
		</td>
	</tr>
</table>
