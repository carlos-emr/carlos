<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `efmpatientformlistdeleted.jsp` for the eForm workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>
<%
	if(session.getAttribute("userrole") == null )  response.sendRedirect(request.getContextPath() + "/logoutPage");

	String demographic_no = request.getParameter("demographic_no");
	String deepColor = "#CCCCFF" , weakColor = "#EEEEFF" ;
%>
<%@ page import="java.util.*, io.github.carlos_emr.carlos.eform.*"%>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%
	LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
	String country = request.getLocale().getCountry();
	String orderByRequest = request.getParameter("orderby");
	String orderBy = "";
	if (orderByRequest == null) orderBy = EFormUtil.DATE;
	else if (orderByRequest.equals("form_subject")) orderBy = EFormUtil.SUBJECT;
	else if (orderByRequest.equals("form_name")) orderBy = EFormUtil.NAME;

	String appointment = request.getParameter("appointment");
	String parentAjaxId = request.getParameter("parentAjaxId");
%>
<%!
	DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
%>
<%
	Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographic_no);
%>


<html>
	<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
		<title>
            <fmt:message key="eform.showmyform.title" />
        </title>

		<link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
		<link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet">
		<link href="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet">


		<script src="${pageContext.request.contextPath}/js/global.js"></script>
		<script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
		<script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
		<script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
		<script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
		<script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>

		<script src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>
		<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>

		<script>

			function popupPage(varpage, windowname) {
				let page = "" + varpage;
				windowprops = "height=700,width=800,location=no,"
						+ "scrollbars=yes,menubars=no,status=yes,toolbars=no,resizable=yes,top=10,left=200";
				let popup = window.open(page, windowname, windowprops);
				if (popup != null) {
					if (popup.opener == null) {
						popup.opener = self;
					}
					popup.focus();
				}
			}

			function updateAjax() {
				let parentAjaxId = "<carlos:encode value='<%= parentAjaxId %>' context="javaScriptBlock"/>";
				// Same guard as efmpatientformlist.jsp: reached from the master record this
				// page has no opener, an absent parentAjaxId encodes to "" (not "null"), and
				// the unguarded access threw a TypeError on unload -- including during the
				// Restore submission itself (issue #4130).
				try {
					if (parentAjaxId && parentAjaxId !== "null" && window.opener && !window.opener.closed
							&& window.opener.document && window.opener.document.forms['encForm']) {
						window.opener.document.forms['encForm'].elements['reloadDiv'].value = parentAjaxId;
						window.opener.updateNeeded = true;
					}
				} catch (e) {
					// Cross-origin or closed opener — nothing to update; ignore.
				}
			}

			$(document).ready(function() {

				let table = jQuery('#efmTable').DataTable({
					"pageLength": 15,
					"lengthMenu": [ [15, 30, 60, 120, -1], [15, 30, 60, 120, "<fmt:message key='demographic.search.All'/>"] ],
					"order": [2],
					"language": {
						"url": "<%=request.getContextPath() %>/library/DataTables/i18n/<fmt:message key='global.i18n.datatablescode'/>.json"
					}
				});

			});
		</script>
		<style>
			html {
			    overscroll-behavior: none;
			}

			:root *:not(h2, .h2) {
				font-family: Arial, "Helvetica Neue", Helvetica, sans-serif !important;
				font-size: 12px;
				-webkit-font-smoothing: antialiased;
				-moz-osx-font-smoothing: grayscale;
			}

			#heading h2 {
				display: inline-block;
			}

			#heading span {
				margin-left:50px;
			}


			:root a {
				color:blue;
			}

			div.menu-columns {
				display: flex;
				gap: 10px;
			}

			div.left-column {
				display: flex;
				flex-direction: column;
				gap: 5px;
				flex-basis: max-content;
				text-wrap: nowrap;
			}
		</style>
		<script>
			function unRemoveEForm(fdid, demographicNo, parentAjaxId) {
				// appointment/orderby: list state the post-restore redirect restores (UnRemEFormController#getRedirectTarget).
				// carlosPostForm attaches the CSRF token, which CSRFGuard cannot
				// inject into a runtime-built form in time (#4130).
				carlosPostForm('${carlos:forJavaScript(pageContext.request.contextPath)}/eform/unRemoveEForm', {fdid: fdid, demographic_no: demographicNo, parentAjaxId: parentAjaxId,
					appointment: '<carlos:encode value='<%= appointment %>' context="javaScript"/>', orderby: '<carlos:encode value='<%= orderByRequest %>' context="javaScript"/>'});
			}
		</script>
	</head>
	<body onpagehide="if (!event.persisted) updateAjax()" >
	<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
	<div class="container">
	<div id="heading">
		<h2>
			<svg style="color:red;" xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-file-earmark-excel" viewBox="0 0 16 16">
				<path d="M5.884 6.68a.5.5 0 1 0-.768.64L7.349 10l-2.233 2.68a.5.5 0 0 0 .768.64L8 10.781l2.116 2.54a.5.5 0 0 0 .768-.641L8.651 10l2.233-2.68a.5.5 0 0 0-.768-.64L8 9.219l-2.116-2.54z"></path>
				<path d="M14 14V4.5L9.5 0H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2M9.5 3A1.5 1.5 0 0 0 11 4.5h2V14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V2a1 1 0 0 1 1-1h5.5z"></path>
			</svg>
			<fmt:message key="eform.independent.btnDeleted" />
		</h2>
		<span><carlos:encode value='<%= demographic.getDisplayName() %>' context="html"/></span>
	</div>
		<div class="menu-columns">
			<div class="left-column">

				<a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>"><fmt:message key="demographic.demographiceditdemographic.btnMasterFile" /></a>

				
				<a href="efmformslistadd?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>" class="current">
                    <fmt:message key="eform.showmyform.btnAddEForm"/></a>
				<a href="efmpatientformlist?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>">
                    <fmt:message key="eform.calldeletedformdata.btnGoToForm"/></a>
<%--			<a href="efmpatientformlistdeleted?demographic_no=<e:forUriComponent value='<%= demographic_no %>' />&appointment=<%=appointment%>&parentAjaxId=<%=parentAjaxId%>">
                    <fmt:message key="eform.showmyform.btnDeleted"/></a>--%>
				<% if (EFormLibraryAccess.canWrite(SpringUtils.getBean(SecurityInfoManager.class), loggedInInfo)) { %>
					<a href="#" onclick="javascript: return popup(600, 1200, '${pageContext.request.contextPath}/administration?show=Forms', 'manageeforms');" style="color: #835921;">
                        <fmt:message key="eform.showmyform.msgManageEFrm"/></a>
				<% } %>
			</div>
			<div class="right-column">
				

				<table id="efmTable" class="table table-striped table-sm dataTable no-footer">
					<thead>
					<tr>
						<th>
                            <fmt:message key="eform.showmyform.btnFormName" />
						</th>
						<th>
                            <fmt:message key="eform.showmyform.btnSubject" />
                        </th>
						<th>
                            <fmt:message key="eform.showmyform.formDate" />
                        </th>
						<th>
                            <fmt:message key="eform.showmyform.msgAction" />
                        </th>
					</tr>
					</thead>
					<tbody>
					<%
						ArrayList<HashMap<String, ? extends Object>> forms = EFormUtil.listPatientEForms(loggedInInfo, orderBy, EFormUtil.DELETED, demographic_no, null);
						for (int i=0; i< forms.size(); i++) {
							HashMap<String, ? extends Object> curform = forms.get(i);
					%>
					<tr>
						<td><a href="#"
						       ONCLICK="popupPage('efmshowform_data?fdid=<%= curform.get("fdid")%>', '<%="FormPD" + i%>'); return false;"
						       TITLE="View Form"
						       onmouseover="window.status='View This Form'; return true"><carlos:encode value='<%= (String)curform.get("formName") %>' context="html"/></a></td>
						<td><carlos:encode value='<%= (String)curform.get("formSubject") %>' context="html"/></td>
						<td ><%=curform.get("formDate")%></td>
						<td>
                            <% if (Boolean.TRUE.equals(curform.get("replaced"))) { %>
                                <fmt:message key="eform.history.replaced" />
                            <% } else { %>
                                <a
								href="javascript:void(0);" onClick="if(confirm('Are you sure you want to restore this eform?')){unRemoveEForm('<%=curform.get("fdid")%>','<carlos:encode value='<%= demographic_no %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= parentAjaxId %>' context="javaScriptAttribute"/>');}">
                                    <fmt:message key="global.btnRestore" /></a>
                            <% } %>
                        </td>
					</tr>
					<%
						}
					%>
					</tbody>
				</table>
			</div>
		
		</div>
	</div>
	</body>
</html>
