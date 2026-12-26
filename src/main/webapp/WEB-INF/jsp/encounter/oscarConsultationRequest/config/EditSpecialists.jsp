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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="java.util.List" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConTitlebar" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.consult" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.consult");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<!DOCTYPE html>
<html>
    <jsp:useBean id="displayServiceUtil" scope="request"
                 class="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayServiceUtil"/>
    <%
        displayServiceUtil.estSpecialistVector();
    %>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.title"/></title>
    </head>

    <body>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title">
                <fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.title"/>
            </h5>
        </div>

<%
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
        <div class="action-errors">
            <ul>
                <% for (String error : actionErrors) { %>
                    <li><carlos:encode value='<%= error %>' context="html"/></li>
                <% } %>
            </ul>
        </div>
<% } %>

        <div class="row">
            <div class="col-md-3 consult-sidebar">
                <%
                    EctConTitlebar titlebar = new EctConTitlebar(request);
                    out.print(titlebar.estBar(request));
                %>
            </div>

            <div class="col-md-9">
                <%
                    // Set after a saved edit, which returns to this list.
                    String added = (String) request.getAttribute("Added");
                    if (added != null) {
                %>
                <div class="alert alert-success">
                    <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgSpecialistAdded">
                        <%-- fmt:message does not escape its parameters; the name is user-entered. --%>
                        <fmt:param value="<%= SafeEncode.forHtmlContent(added) %>" />
                    </fmt:message>
                </div>
                <% } %>
                <p><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.msgClickOn"/></p>

                <form action="${pageContext.request.contextPath}/encounter/EditSpecialists" method="post">
                    <button type="submit" class="btn btn-danger mb-3" name="delete" value="Delete"
                           onclick="return confirm('Are you sure you want to delete the selected specialists?');"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.btnDeleteSpecialist"/></button>
                    <table class="table table-sm table-hover table-bordered">
                        <thead>
                            <tr>
                                <th class="col-checkbox">&nbsp;</th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.specialist"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.address"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.phone"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.fax"/></th>
                            </tr>
                        </thead>
                        <tbody>
                            <%
                                for (int i = 0; i < displayServiceUtil.specIdVec.size(); i++) {
                                    String specId = displayServiceUtil.specIdVec.elementAt(i);
                                    String fName = displayServiceUtil.fNameVec.elementAt(i);
                                    String lName = displayServiceUtil.lNameVec.elementAt(i);
                                    String proLetters = displayServiceUtil.proLettersVec.elementAt(i);
                                    String address = displayServiceUtil.addressVec.elementAt(i);
                                    String phone = displayServiceUtil.phoneVec.elementAt(i);
                                    String fax = displayServiceUtil.faxVec.elementAt(i);
                                    String contextPath = request.getContextPath();
                                    String url = contextPath + "/encounter/EditSpecialists?specId=" + specId;
                            %>
                            <tr>
                                <td><input type="checkbox" name="specialists" value="<%=specId%>"></td>
                                <td><a href="<%= url %>"><carlos:encode value='<%= lName + " " + fName + " " + (proLetters == null ? "" : proLetters) %>' context="html"/></a></td>
                                <td><carlos:encode value='<%= address %>' context="html"/></td>
                                <td><carlos:encode value='<%= phone %>' context="html"/></td>
                                <td><carlos:encode value='<%= fax %>' context="html"/></td>
                            </tr>
                            <% } %>
                        </tbody>
                    </table>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>
