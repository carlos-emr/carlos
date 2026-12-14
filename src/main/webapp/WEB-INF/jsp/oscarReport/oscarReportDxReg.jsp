<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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
<%-- Disease Registry report and spreadsheet export controls. Preserves the selected
     provider_no (provider, group or *) after searches and status changes.
     Parameters: provider_no selects a provider, a group (_grp_ prefix), or all providers (*).
     @since 2026-10-02 --%>
<%--
  Page role: Renders `oscarReportDxReg.jsp` for the reporting workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@ include file="/taglibs.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>




<%@ page import="java.util.*, java.sql.*" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MyGroup" %>

<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    MyGroupDao myGroupDao = SpringUtils.getBean(MyGroupDao.class);
%>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.DiseaseRegistry"/></title>

        <meta charset="UTF-8">

        <link rel="stylesheet" type="text/css" media="all"
              href="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui.theme-1.14.2.min.css"/>
        <link rel="stylesheet" type="text/css" media="all"
              href="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui.structure-1.14.2.min.css"/>
        <link href="${pageContext.servletContext.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet" type="text/css"/>
        <link type="text/css" media="all" href="${pageContext.servletContext.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"
              rel="stylesheet">
        <link href="${pageContext.servletContext.contextPath}/library/DataTables/Responsive-2.4.1/css/responsive.dataTables.min.css"
              rel="stylesheet" type="text/css"/>

        <script type="text/javascript"
                src="${pageContext.servletContext.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
                <script src="${pageContext.servletContext.contextPath}/library/jquery/jquery-compat.js"></script>
        <script type="text/javascript"
                src="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <script type="text/javascript" src="${pageContext.servletContext.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
        <script type="text/javascript" src="${pageContext.servletContext.contextPath}/js/dxJSONCodeSearch.js"></script>
        <script type="text/javascript"
                src="${pageContext.servletContext.contextPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
        <script type="text/javascript"
                src="${pageContext.servletContext.contextPath}/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>
        <script type="text/javascript"
                src="${pageContext.servletContext.contextPath}/library/DataTables/Responsive-2.4.1/js/dataTables.responsive.min.js"></script>

        <script type="text/javascript">
            var ctx = "${pageContext.servletContext.contextPath}";

            function setAction(target) {
                document.forms[0].action.value = target;
            };

            $(document).ready(function () {
                $('#listview').DataTable({
                    responsive: true
                });
            });

        </script>
        <style>
            .ui-autocomplete {
                max-height: 200px;
                overflow-y: auto;
                /* prevent horizontal scrollbar */
                overflow-x: hidden;
                width: 200px;
            }

            /* IE 6 doesn't support max-height
                   * we use height instead, but this forces the menu to always be this tall
                   */
            * html .ui-autocomplete {
                height: 100px;
            }
        </style>

    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>
    <%
        ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        String curUser_no = (String) session.getAttribute("user");
        String mygroupno = request.getParameter("provider_no");
        boolean useProviderPreference = mygroupno == null || mygroupno.isBlank();
        if (useProviderPreference && providerPreference != null) mygroupno = providerPreference.getMyGroupNo();
        if (mygroupno == null || mygroupno.isBlank()) mygroupno = "*";
        pageContext.setAttribute("mygroupno", mygroupno);
        String radiostatus = (String) request.getAttribute("radiovaluestatus");
        if (radiostatus == null || radiostatus.isEmpty()) {
            radiostatus = (String) session.getAttribute("radiovaluestatus");
        }
        if (radiostatus == null || radiostatus.isEmpty()) {
            radiostatus = "patientRegistedAll";
            session.setAttribute("radiovaluestatus", radiostatus);
        }
        String formAction = request.getContextPath() + "/report/DxresearchReport?method=" + io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(radiostatus);
        request.setAttribute("radiostatus", radiostatus);
        request.setAttribute("codeSearch", request.getSession().getAttribute("codeSearch"));
        //request.setAttribute("editingCode", request.getSession().getAttribute("editingCode"));
        String editingCodeType = (String) session.getAttribute("editingCodeType");
        String editingCodeCode = (String) session.getAttribute("editingCodeCode");
        String editingCodeDesc = (String) session.getAttribute("editingCodeDesc");

    %>
    <body>

    <div class="container-fluid">
        <div class="navbar">
            <div class="container-fluid">
                <a class="navbar-brand" href="#"><fmt:message key="admin.admin.DiseaseRegistry"/></a>
            </div>
        </div>

        <div class="card card-body bg-body-tertiary">
            <form action="${pageContext.request.contextPath}/report/DxresearchReport?method=addSearchCode" method="post" accept-charset="UTF-8">
                <div class="row">
                    <input type="hidden" name="action" value="NA"/>
                    <label for="dxQuickListName" class="visually-hidden">Add Dx QuickList</label>
                    <%-- One-shot Add control: whatever it holds is posted with every Add, a single
                         code included, so it always renders on the empty placeholder. It reads
                         dxReportQuickLists, which the action builds for every render; the patient
                         Disease Registry's session allQuickLists marks a default list and must not
                         reach this page (#4547). --%>
                    <select name="quickListName" class="sel" id="dxQuickListName">
                        <option value="">Add Dx QuickList</option>
                        <c:forEach var="quickLists" items="${dxReportQuickLists.dxQuickListBeanVector}">
                            <option value="${carlos:forHtmlAttribute(quickLists.quickListName)}">
                                ${carlos:forHtml(quickLists.quickListName)}
                            </option>
                        </c:forEach>
                    </select>
                    OR
                    <select name="codesystem" class="sel" id="codingSystem">
                        <option value="">Select Coding System</option>
                        <c:forEach var="codingSys" items="${codingSystem.codingSystems}">
                            <option value="${carlos:forHtmlAttribute(codingSys)}">${carlos:forHtml(codingSys)}</option>
                        </c:forEach>
                    </select>
                    <input type="text" id="codesearch" placeholder="search description" name="codesearch"
                           class="col-md-4 jsonDxSearch"/>
                </div>
                <div class="row">
                    <input type="submit" class="btn btn-primary" value="Add" />
                    <input type="button" class="btn btn-danger" value="Clear"
                           onclick="javascript:this.form.action='${pageContext.servletContext.contextPath}/report/DxresearchReport?method=clearSearchCode';this.form.submit()"/>
                </div>
            </form>

        </div>
        <div class="row">
            <strong>Search all patients with disease codes:</strong>
        </div>

        <form action="<carlos:encode value='<%= formAction %>' context="htmlAttribute"/>" method="post" class="d-flex flex-wrap align-items-center gap-2" accept-charset="UTF-8">

            <div class="row">
                <c:if test="${not empty codeSearch}">
                <table class="table table-sm table-striped" id="codeSearch" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
<thead><tr>
                    <th scope="col">Code System</th>
                    <th scope="col">Code</th>
                    <th scope="col">Description</th>
                </tr></thead>
<tbody><c:forEach var="codeSearch" items="${codeSearch}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                    <td>${carlos:forHtml(codeSearch.type)}</td>
                    <td>${carlos:forHtml(codeSearch.dxSearchCode)}</td>
                    <td>${carlos:forHtml(codeSearch.description)}</td>
                </tr></c:forEach></tbody>
</table>
                </c:if>
<c:if test="${empty codeSearch}">Nothing found to display.</c:if>
            </div>
            <div class="row">
                <div class="form-check form-check-inline">
                    <input type="radio" class="form-check-input" name="SearchBy" value="patientRegistedDistincted"
                           id="SearchBy_Distincted" <c:if test="${radiostatus == 'patientRegistedDistincted'}">checked</c:if>
                           onclick="javascript:this.form.action='<%= request.getContextPath()%>/report/DxresearchReport?method=patientRegistedDistincted'">
                    <label class="form-check-label" for="SearchBy_Distincted">ALL(distincted)</label>
                </div>
                <div class="form-check form-check-inline">
                    <input type="radio" class="form-check-input" name="SearchBy" value="patientRegistedAll"
                           id="SearchBy_All" <c:if test="${radiostatus == 'patientRegistedAll'}">checked</c:if>
                           onclick="javascript:this.form.action='<%= request.getContextPath()%>/report/DxresearchReport?method=patientRegistedAll'">
                    <label class="form-check-label" for="SearchBy_All">ALL</label>
                </div>
                <div class="form-check form-check-inline">
                    <input type="radio" class="form-check-input" name="SearchBy" value="patientRegistedActive"
                           id="SearchBy_Active" <c:if test="${radiostatus == 'patientRegistedActive'}">checked</c:if>
                           onclick="javascript:this.form.action='<%= request.getContextPath()%>/report/DxresearchReport?method=patientRegistedActive'">
                    <label class="form-check-label" for="SearchBy_Active">Active</label>
                </div>
                <div class="form-check form-check-inline">
                    <input type="radio" class="form-check-input" name="SearchBy" value="patientRegistedDeleted"
                           id="SearchBy_Deleted" <c:if test="${radiostatus == 'patientRegistedDeleted'}">checked</c:if>
                           onclick="javascript:this.form.action='<%= request.getContextPath()%>/report/DxresearchReport?method=patientRegistedDeleted'">
                    <label class="form-check-label" for="SearchBy_Deleted">Deleted</label>
                </div>
                <div class="form-check form-check-inline">
                    <input type="radio" class="form-check-input" name="SearchBy" value="patientRegistedResolve"
                           id="SearchBy_Resolved" <c:if test="${radiostatus == 'patientRegistedResolve'}">checked</c:if>
                           onclick="javascript:this.form.action='<%= request.getContextPath()%>/report/DxresearchReport?method=patientRegistedResolve'">
                    <label class="form-check-label" for="SearchBy_Resolved">Resolved</label>
                </div>


                <select id="provider_no" name="provider_no" class="sel">
                    <option value="*" <%= "*".equals(mygroupno) ? "selected" : "" %>><fmt:message key="report.reportindex.formAllProviders"/></option>

                    <option disabled>___________</option>

                    <security:oscarSec roleName="<%=roleName$%>" objectName="_team_schedule_only" rights="r"
                                       reverse="false">
                        <%
                            for (Provider p : providerDao.getActiveProviders()) {
                        %>
                        <option value="<carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/>" <%=mygroupno.equals(p.getProviderNo()) ? "selected" : ""%>>
                            <carlos:encode value='<%= p.getFormattedName() %>' context="html"/>
                        </option>
                        <%
                            }
                        %>
                    </security:oscarSec>
                    <security:oscarSec roleName="<%=roleName$%>" objectName="_team_schedule_only" rights="r"
                                       reverse="true">

                        <%
                            for (MyGroup g : myGroupDao.searchmygroupno()) {

                        %>
                        <option value="<carlos:encode value='<%= "_grp_" + g.getId().getMyGroupNo() %>' context="htmlAttribute"/>" <%=(mygroupno.equals("_grp_" + g.getId().getMyGroupNo())
                                || (useProviderPreference && mygroupno.equals(g.getId().getMyGroupNo()))) ? "selected" : ""%>><carlos:encode value='<%= g.getId().getMyGroupNo() %>' context="html"/>
                        </option>
                        <%
                            }

                            for (Provider p : providerDao.getActiveProviders()) {
                        %>
                        <option value="<carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/>" <%=mygroupno.equals(p.getProviderNo()) ? "selected" : ""%>><carlos:encode value='<%= p.getFormattedName() %>' context="html"/>
                        </option>
                        <%
                            }
                        %>
                    </security:oscarSec>

                </select>


                <input type="submit" class="btn btn-primary" value="Search" />
            </div>

            <h3>Results</h3>
            <div class="row">
                <table class="table table-striped table-hover table-sm" id="listview">
<thead><tr>
                    <th scope="col">First Name</th>
                    <th scope="col">Last Name</th>
                    <th scope="col">Sex</th>
                    <th scope="col">DOB</th>
                    <th scope="col">Phone</th>
                    <th scope="col">HIN</th>
                    <th scope="col">Code System</th>
                    <th scope="col">Code</th>
                    <th scope="col">Start Date</th>
                    <th scope="col">Update Date</th>
                    <th scope="col">Status</th>
                </tr></thead>
<tbody><c:forEach var="listview" items="${listview}" varStatus="tableRowStatus"><tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                    <td>${carlos:forHtml(listview.strFirstName)}</td>
                    <td>${carlos:forHtml(listview.strLastName)}</td>
                    <td>${carlos:forHtml(listview.strSex)}</td>
                    <td>${carlos:forHtml(listview.strDOB)}</td>
                    <td>${carlos:forHtml(listview.strPhone)}</td>
                    <td>${carlos:forHtml(listview.strHIN)}</td>
                    <td>${carlos:forHtml(listview.strCodeSys)}</td>
                    <td>${carlos:forHtml(listview.strCode)}</td>
                    <td>${carlos:forHtml(listview.strStartDate)}</td>
                    <td>${carlos:forHtml(listview.strUpdateDate)}</td>
                    <td>${carlos:forHtml(listview.strStatus)}</td>
                </tr></c:forEach></tbody>
</table>
            </div>


            <c:if test="${not empty listview}">
                <c:choose>
                    <c:when test="${not empty dxExportToken}">
                        <input type="hidden" name="exportToken" value="${carlos:forHtmlAttribute(dxExportToken)}"/>
                        <input type="button" class="btn btn-secondary" value="Download Excel"
                               onclick="javascript:this.form.action='${pageContext.servletContext.contextPath}/report/DxresearchReport?method=patientExcelReport';this.form.submit()">
                    </c:when>
                    <c:otherwise>
                        <div class="alert alert-warning" role="alert">
                            Report export exceeds the configured download size limit. Narrow the report criteria to export.
                        </div>
                    </c:otherwise>
                </c:choose>
            </c:if>

        </form>
    </div>
    </body>
</html>
