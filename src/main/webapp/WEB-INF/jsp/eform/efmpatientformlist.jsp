<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
  Page role: Renders `efmpatientformlist.jsp` for the eForm workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>

<%@ page import="io.github.carlos_emr.carlos.eform.EFormLibraryAccess" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@page import="java.util.*,io.github.carlos_emr.carlos.eform.*" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@ taglib uri="jakarta.tags.core" prefix="c"%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String demographic_no = request.getParameter("demographic_no");
    String deepColor = "#CCCCFF", weakColor = "#EEEEFF";

	if (session.getAttribute("userrole") == null) {
		response.sendRedirect(request.getContextPath() + "/logoutPage");
	}
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    String country = request.getLocale().getCountry();
    String orderByRequest = request.getParameter("orderby");
    String orderBy = "";
	if (orderByRequest == null) {
		orderBy = EFormUtil.DATE;
	} else if (orderByRequest.equals("form_subject")) {
		orderBy = EFormUtil.SUBJECT;
	} else if (orderByRequest.equals("form_name")) {
		orderBy = EFormUtil.NAME;
	}

    String groupView = request.getParameter("group_view");
    if (groupView == null) {
        groupView = "";
    }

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
            <fmt:message key="eform.showmyform.title"/>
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

        <script src="${pageContext.request.contextPath}/js/jquery.fileDownload.js"></script>
        <script src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>

        <script>

			$(document).ready(function () {
				let table = jQuery('#efmTable').DataTable({
					"lengthMenu": [[15, 30, 60, 120, -1], [15, 30, 60, 120, "<fmt:message key='demographic.search.All'/>"]],
					"order": [2],
					columnDefs: [{ orderable: false, targets: 3 }],
					"language": {
						"url": "<%=request.getContextPath() %>/library/DataTables/i18n/<fmt:message key='global.i18n.datatablescode'/>.json"
					}
				});

			});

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

			function checkSelectBox() {
				let selectVal = document.forms[0].group_view.value;
				if (selectVal === "default") {
					return false;
				}
			}

			function updateAjax() {
				let parentAjaxId = "<carlos:encode value='<%= parentAjaxId %>' context="javaScriptBlock"/>";
				// Guard the opener: this page is normally an eChart popup, but a direct
				// navigation (bookmark, new tab) has no opener and the unguarded access
				// threw a TypeError from the onunload handler on every close. Reading
				// window.opener.document also throws a cross-origin SecurityError when the
				// opener is a foreign origin (external-site link opened in a new tab), so the
				// whole access is wrapped in try/catch to fail closed rather than throw.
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
    </head>

    <body onunload="updateAjax()">
    <div class="container">
        <div id="heading">
            <h2>
                <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-file-earmark-ruled" viewBox="0 0 16 16">
                    <path d="M14 14V4.5L9.5 0H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2M9.5 3A1.5 1.5 0 0 0 11 4.5h2V9H3V2a1 1 0 0 1 1-1h5.5zM3 12v-2h2v2zm0 1h2v2H4a1 1 0 0 1-1-1zm3 2v-2h7v1a1 1 0 0 1-1 1zm7-3H6v-2h7z"></path>
                </svg>
                <fmt:message key="eform.showmyform.msgFormLybrary"/>
            </h2>
            <span><carlos:encode value='<%= demographic.getDisplayName() %>' context="html"/></span>
        </div>
        <div class="menu-columns">

            <div class="left-column">

                <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>">
                    <fmt:message key="demographic.demographiceditdemographic.btnMasterFile"/></a>
                <a href="efmformslistadd?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>"
                   class="current"> <fmt:message key="eform.showmyform.btnAddEForm"/></a>
                <a href="efmpatientformlist?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>">
                    <fmt:message key="eform.calldeletedformdata.btnGoToForm"/></a>
                <jsp:include page="efmviewgroups.jsp">
                    <jsp:param name="url" value="${pageContext.request.contextPath}/eform/efmpatientformlist"/>
                    <jsp:param name="groupView" value="<%= groupView %>"/>
                    <jsp:param name="patientGroups" value="1"/>
                    <jsp:param name="parentAjaxId" value="<%=parentAjaxId%>"/>
                </jsp:include>

                <a href="efmpatientformlistdeleted?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>">
                    <fmt:message key="eform.showmyform.btnDeleted"/></a>

                <% if (EFormLibraryAccess.canWrite(SpringUtils.getBean(SecurityInfoManager.class),
                        LoggedInInfo.getLoggedInInfoFromSession(request))) { %>">
                    <a href="#" onclick="javascript: return popup(600, 1200, '${pageContext.request.contextPath}/administration?show=Forms', 'manageeforms');" style="color: #835921;">
                       <fmt:message key="eform.showmyform.msgManageEFrm"/></a>
                <% } %>

            </div>
            <div class="right-column">

                <table id="efmTable" class="table table-striped table-sm dataTable no-footer">
                    <thead>
                    <tr>
                        <th>
                            <fmt:message key="eform.showmyform.btnFormName"/>
                        </th>
                        <th>
                            <fmt:message key="eform.showmyform.btnSubject"/>
                        </th>
                        <th>
                            <fmt:message key="eform.showmyform.formDate"/>
                        </th>
                        <th>
                            <fmt:message key="eform.showmyform.msgAction"/>
                        </th>
                    </tr>
                    </thead>
                    <tbody>
                    <%
                        ArrayList<HashMap<String, ? extends Object>> eForms;
                        if (groupView.equals("")) {
                            eForms = EFormUtil.listPatientEForms(orderBy, EFormUtil.CURRENT, demographic_no, roleName$);
                        } else {
                            eForms = EFormUtil.listPatientEForms(orderBy, EFormUtil.CURRENT, demographic_no, groupView, roleName$);
                        }

                        for (int i = 0; i < eForms.size(); i++) {
                            HashMap<String, ? extends Object> curform = eForms.get(i);
                    %>
                    <c:set var="__enc_1"><carlos:encode value='<%= appointment %>' context="uriComponent"/></c:set>
                    <tr>

                        <td><a href="#"
                               ONCLICK="popupPage('efmshowform_data?fdid=<carlos:encode value='<%= (String) curform.get("fdid") %>' context="uriComponent"/>&appointment=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>', '<%="FormP" + i%>'); return false;"
                               TITLE="<fmt:message key="eform.showmyform.msgViewFrm"/>"
                               onmouseover="window.status='<fmt:message key="eform.showmyform.msgViewFrm"/>'; return true"><carlos:encode value='<%= (String)curform.get("formName") %>' context="html"/>
                        </a></td>
                        <td><carlos:encode value='<%= (String)curform.get("formSubject") %>' context="html"/>
                        </td>
                        <td><carlos:encode value='<%= (String) curform.get("formDate") %>' context="html"/>
                        </td>
                        <td>
                            <form method="post" action="${pageContext.request.contextPath}/eform/removeEForm" style="display:inline;">
                                <input type="hidden" name="fdid" value="<carlos:encode value='<%= (String) curform.get("fdid") %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="group_view" value="<carlos:encode value='<%= groupView %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographic_no %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= parentAjaxId %>' context="htmlAttribute"/>"/>
                                <%-- List state the post-delete redirect restores (RemEForm2Action#getRedirectTarget). --%>
                                <input type="hidden" name="appointment" value="<carlos:encode value='<%= appointment %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="orderby" value="<carlos:encode value='<%= orderByRequest %>' context="htmlAttribute"/>"/>
                                <a style="color:red;" href="javascript:void(0);" onclick="if(confirm('Are you sure you want to delete this eform?')){this.closest('form').submit();}">
                                    <fmt:message key="eform.uploadimages.btnDelete"/></a>
                            </form>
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
