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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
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
<%@ page import="io.github.carlos_emr.carlos.utility.FormSubmissionGuard" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<fmt:message var="operation" key="${empty id ? 'encounter.oscarConsultationRequest.config.AddInstitution.addOperation' : 'encounter.oscarConsultationRequest.config.AddInstitution.updateOperation'}"/>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title>${carlos:forHtml(operation)}</title>
    </head>

    <body>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title">${carlos:forHtml(operation)}</h5>
        </div>

<c:if test="${not empty actionErrors}">
    <div class="action-errors">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>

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

                <form action="${pageContext.request.contextPath}${empty id ? '/encounter/AddInstitution' : '/encounter/UpdateInstitution'}" method="post">
                    <c:if test="${empty id}">
                        <%-- One entry for each rendering: a second click, or a reload after an add, ends as the first add did.
                             The page that confirms an add gets a token of its own, so another entry can follow. --%>
                        <input type="hidden" name="<%= FormSubmissionGuard.PARAMETER %>"
                               value="<carlos:encode value='<%= FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_INSTITUTION_ADD, null) %>' context="htmlAttribute"/>"/>
                    </c:if>
                    <c:if test="${not empty id}">
                        <input type="hidden" name="id" id="id" value="<carlos:encode value='${id}' context="htmlAttribute"/>"/>
                    </c:if>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="inst-name" class="form-label">Name</label>
                            <input type="text" name="name" id="inst-name" maxlength="255" class="form-control" value="<carlos:encode value='${institution.name}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="address" class="form-label">Address</label>
                            <input type="text" name="address" id="address" maxlength="255" class="form-control" value="<carlos:encode value='${institution.address}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="city" class="form-label">City</label>
                            <input type="text" name="city" id="city" maxlength="100" class="form-control" value="<carlos:encode value='${institution.city}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="province" class="form-label">Province</label>
                            <input type="text" name="province" id="province" maxlength="100" class="form-control" value="<carlos:encode value='${institution.province}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="postal" class="form-label">Postal Code</label>
                            <input type="text" name="postal" id="postal" maxlength="10" class="form-control" value="<carlos:encode value='${institution.postal}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="phone" class="form-label">Phone</label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="phone" id="phone" class="form-control" value="<carlos:encode value='${institution.phone}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="fax" class="form-label">Fax</label>
                            <input data-carlos-phone="fax" data-carlos-phone-notes="annotation" type="text" name="fax" id="fax" class="form-control" value="<carlos:encode value='${institution.fax}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="website" class="form-label">Website</label>
                            <input type="text" name="website" id="website" maxlength="100" class="form-control" value="<carlos:encode value='${institution.website}' context="htmlAttribute"/>"/>
                        </div>
                        <div class="col-md-6">
                            <label for="email" class="form-label">Email</label>
                            <input type="text" name="email" id="email" maxlength="50" class="form-control" value="<carlos:encode value='${institution.email}' context="htmlAttribute"/>"/>
                        </div>
                    </div>
                    <div class="row mb-3">
                        <div class="col-md-6">
                            <label for="annotation" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.Annotation"/></label>
                            <textarea name="annotation" id="annotation" class="form-control" rows="3"><carlos:encode value='${institution.annotation}' context="html"/></textarea>
                        </div>
                    </div>
                    <input type="submit" class="btn btn-primary" value="<carlos:encode value='${operation}' context="htmlAttribute"/>"/>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>
