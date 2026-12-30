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

<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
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

<%@ page import="io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConTitlebar" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    ResourceBundle oscarR = LocaleUtils.getBundle(request.getLocale());

    String transactionType = new String(oscarR.getString("encounter.oscarConsultationRequest.config.AddInstitution.addOperation"));
    String id = null;
    int whichType = 1;
    if (request.getAttribute("upd") != null) {
        transactionType = new String(oscarR.getString("encounter.oscarConsultationRequest.config.AddInstitution.updateOperation"));
        whichType = 2;
        id = (String) request.getAttribute("id");
    }
%>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><%=transactionType%></title>
    </head>

    <body>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title"><%=transactionType%></h5>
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
                    String added = (String) request.getAttribute("Added");
                    if (added != null) {
                %>
                <div class="alert alert-success">
                    <fmt:message key="encounter.oscarConsultationRequest.config.AddInstitution.msgInstitutionAdded">
                        <%-- fmt:message does not escape its parameters; the name is user-entered. --%>
                        <fmt:param value="<%= SafeEncode.forHtmlContent(added) %>" />
                    </fmt:message>
                </div>
                <% } %>

                <form action="${pageContext.request.contextPath}/encounter/AddInstitution" method="post">
                    <input type="hidden" name="id" id="id" value="<carlos:encode value='<%= id != null ? id : "" %>' context="htmlAttribute"/>"/>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="inst-name" class="form-label">Name</label>
                            <input type="text" name="name" id="inst-name" class="form-control" value="<carlos:encode value='${name}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="address" class="form-label">Address</label>
                            <input type="text" name="address" id="address" class="form-control" value="<carlos:encode value='${address}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="city" class="form-label">City</label>
                            <input type="text" name="city" id="city" class="form-control" value="<carlos:encode value='${city}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="province" class="form-label">Province</label>
                            <input type="text" name="province" id="province" class="form-control" value="<carlos:encode value='${province}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="postal" class="form-label">Postal Code</label>
                            <input type="text" name="postal" id="postal" class="form-control" value="<carlos:encode value='${postal}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="phone" class="form-label">Phone</label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="phone" id="phone" class="form-control" value="<carlos:encode value='${phone}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="fax" class="form-label">Fax</label>
                            <input data-carlos-phone="fax" data-carlos-phone-notes="annotation" type="text" name="fax" id="fax" class="form-control" value="<carlos:encode value='${fax}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="website" class="form-label">Website</label>
                            <input type="text" name="website" id="website" class="form-control" value="<carlos:encode value='${website}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="email" class="form-label">Email</label>
                            <input type="text" name="email" id="email" class="form-control" value="<carlos:encode value='${email}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-3">
                        <div class="col-md-6">
                            <label for="annotation" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.Annotation"/></label>
                            <textarea name="annotation" id="annotation" class="form-control" rows="3"><carlos:encode value='${annotation}' context="html"/></textarea>
                        </div>
                    </div>
                    <input type="hidden" name="whichType" value="<%=whichType%>"/>
                    <input type="submit" class="btn btn-primary" name="transType" value="<%=transactionType%>"/>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>
