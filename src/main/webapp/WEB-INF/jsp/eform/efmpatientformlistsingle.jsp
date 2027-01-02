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
  Page role: Renders `efmpatientformlistsingle.jsp` for the eForm workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@page import="java.util.*,io.github.carlos_emr.carlos.eform.*" %>

<%@ page import="io.github.carlos_emr.carlos.eform.EFormUtil" %>

<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%
    String demographic_no = request.getParameter("demographic_no");
    String deepColor = "#CCCCFF", weakColor = "#EEEEFF";

    if (session.getAttribute("userrole") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    String country = request.getLocale().getCountry();

    String fdid = request.getParameter("fdid");
    if (ScreenInput.positiveId(fdid) == null) {
        ScreenInput.badRequest(response, out, "A numeric fdid is required.");
        return;
    }
    String orderByRequest = request.getParameter("orderby");
    String orderBy = "";
    if (orderByRequest == null) orderBy = EFormUtil.DATE;
    else if (orderByRequest.equals("form_subject")) orderBy = EFormUtil.SUBJECT;
    else if (orderByRequest.equals("form_name")) orderBy = EFormUtil.NAME;

    String appointment = request.getParameter("appointment");
    String parentAjaxId = request.getParameter("parentAjaxId");

%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="eform.showmyform.title"/></title>

		<link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet"><!-- Bootstrap -->
		<link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet">

		<script src="${pageContext.request.contextPath}/js/global.js"></script>
		<script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
		<script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
		<script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>

		<script src="${ pageContext.request.contextPath }/library/jquery/jquery-ui-1.14.2.min.js"></script>
		<script src="${ pageContext.request.contextPath }/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
		<script src="${ pageContext.request.contextPath }/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>

		<script src="${ pageContext.request.contextPath }/js/jquery.fileDownload.js"></script>
		<script src="${ pageContext.request.contextPath }/share/javascript/Oscar.js"></script>
		<%-- The former #tblEforms DataTable init was dead code: no element on this
		     page carries that id, so the selector matched nothing and the call was
		     a silent no-op. Removed rather than repointed — this page's table is
		     the legacy encounterTable layout, not a DataTables candidate. --%>
        <script type="text/javascript" language="javascript">
            function showHtml() {

                //		preparingMessageHtml: "Generating PDF, please wait...",
                //		failMessageHtml: "There was a problem generating PDF, please try again.",
                var content = document.body.innerHTML;
                $.fileDownload(
                    "<%=request.getContextPath()%>/html2pdf",
                    {
                        httpMethod: "POST",
                        data: {"content": content}
                    }
                );
                return false;
            }
        </script>

        <script type="text/javascript" language="javascript">
            function popupPage(varpage, windowname) {
                var page = "" + varpage;
                windowprops = "height=700,width=800,location=no,"
                    + "scrollbars=yes,menubars=no,status=yes,toolbars=no,resizable=yes,top=10,left=200";
                var popup = window.open(page, windowname, windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function checkSelectBox() {
                var selectVal = document.forms[0].group_view.value;
                if (selectVal == "default") {
                    return false;
                }
            }

            function updateAjax() {
                var parentAjaxId = "<carlos:encode value='<%= parentAjaxId %>' context="javaScriptBlock"/>";
                // Guarded as in efmpatientformlist.jsp: the null-safe encoder renders a missing
                // id as "" (never "null"), and window.opener is null when this page is not a
                // popup or the COOP header cut it; unguarded, every unload threw a TypeError.
                try {
                    if (parentAjaxId && parentAjaxId !== "null" && window.opener && !window.opener.closed
                            && window.opener.document && window.opener.document.forms['encForm']) {
                        window.opener.document.forms['encForm'].elements['reloadDiv'].value = parentAjaxId;
                        window.opener.updateNeeded = true;
                    }
                } catch (e) {
                    // Cross-origin or closed opener: nothing to update.
                }

            }
        </script>
        <script type="text/javascript" language="JavaScript"
                src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
    </head>

    <body onpagehide="if (!event.persisted) updateAjax()" class="BodyStyle" vlink="#0000FF">

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><fmt:message key="eform.showmyform.msgFormLybrary"/></td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><a
                                href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableRightColumn" valign="top">

                <div>
                    <table class="elements" width="100%">
                        <tr bgcolor=<%=deepColor%>>
                            <th><fmt:message key="eform.showmyform.btnFormName"/></th>
                            <th><a
                                    href="efmpatientformlistsingle?fdid=<carlos:encode value='<%= fdid %>' context="uriComponent"/>&demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&orderby=form_subject&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>"><fmt:message key="eform.showmyform.btnSubject"/></a></th>
                            <th><a
                                    href="efmpatientformlistsingle?fdid=<carlos:encode value='<%= fdid %>' context="uriComponent"/>&demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&parentAjaxId=<carlos:encode value='<%= parentAjaxId %>' context="uriComponent"/>"><fmt:message key="eform.showmyform.formDate"/></a></th>
                            <th><fmt:message key="eform.showmyform.msgAction"/></th>
                        </tr>
                        <%
                            ArrayList<HashMap<String, ? extends Object>> eForms;
                            eForms = EFormUtil.getFormsSameFidSamePatient(LoggedInInfo.getLoggedInInfoFromSession(request), fdid, orderBy);

                            for (int i = 0; i < eForms.size(); i++) {
                                HashMap<String, ? extends Object> curform = eForms.get(i);
                        %>
                        <%-- Issue #3057 (#2231): the instance name and the subject are stored text (the
                             subject is typed by whoever saved the form), so every map value is encoded
                             for the context it lands in, as efmpatientformlist.jsp already does. --%>
                        <tr bgcolor="<%=((i % 2) == 1)?"#F2F2F2":"white"%>">
                            <td>
                                <a href="#"
                                   ONCLICK="popupPage('efmshowform_data?fdid=<carlos:encode value='<%= (String) curform.get("fdid") %>' context="uriComponent"/>&appointment=<carlos:encode value='<%= appointment %>' context="uriComponent"/>', '<%="FormP" + i%>'); return false;"
                                   TITLE="<fmt:message key="eform.showmyform.msgViewFrm"/>"
                                   onmouseover="window.status='<fmt:message key="eform.showmyform.msgViewFrm"/>'; return true"><carlos:encode value='<%= (String) curform.get("formName") %>' context="html"/>
                                </a>
                            </td>
                            <td><carlos:encode value='<%= (String) curform.get("formSubject") %>' context="html"/>
                            </td>
                            <td align='center'><carlos:encode value='<%= (String) curform.get("formDate") %>' context="html"/>
                            </td>
                            <td align='center'>
                                <form method="post" action="<%= request.getContextPath() %>/eform/removeEForm" style="display:inline;">
                                    <input type="hidden" name="fdid" value="<carlos:encode value='<%= (String) curform.get("fdid") %>' context="htmlAttribute"/>"/>
                                    <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= demographic_no %>' context="htmlAttribute"/>"/>
                                    <input type="hidden" name="callpage" value="single"/>
                                    <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= parentAjaxId %>' context="htmlAttribute"/>"/>
                                    <%-- List state the post-delete redirect restores (RemEForm2Action#getRedirectTarget). --%>
                                    <input type="hidden" name="appointment" value="<carlos:encode value='<%= appointment %>' context="htmlAttribute"/>"/>
                                    <input type="hidden" name="orderby" value="<carlos:encode value='<%= orderByRequest %>' context="htmlAttribute"/>"/>
                                    <a href="javascript:void(0);" onclick="if(confirm('Are you sure you want to delete this eform?')){this.closest('form').submit();}"><fmt:message key="eform.uploadimages.btnDelete"/></a>
                                </form>
                            </td>
                        </tr>
                        <%
                            }
                            if (eForms.size() <= 0) {
                        %>
                        <tr>
                            <td align='center' colspan='5'><fmt:message key="eform.showmyform.msgNoData"/></td>
                        </tr>
                        <%
                            }
                        %>
                    </table>
                    <button onclick="showHtml(); return false;">Save as PDF</button>
                </div>

            </td>
        </tr>
    </table>
    </body>
</html>
