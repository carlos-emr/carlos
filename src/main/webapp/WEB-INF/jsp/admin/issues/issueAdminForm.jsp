<%--

    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Issue Editor: add/edit issue form (Administration > eChart > Issue Editor).

    Rendered by IssueAdmin2Action (route issueAdmin) as its "edit" result, both for
    method=edit and when a save is refused for a duplicate code. The form POSTs
    method=save (or method=cancel) back to issueAdmin.

    This page MUST stay a full HTML document (<head> and <body>). The page is loaded
    as its own document in the Administration panel's iframe, and
    CsrfGuardScriptInjectionFilter only adds the CSRFGuard client before </head> or
    </body>; a response with neither is treated as a fragment and gets nothing.

    @since 2006-11-30
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/struts-tags" prefix="s" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<c:set var="canWriteIssueEditor" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.issueEditor" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<c:if test="${not canWriteIssueEditor}">
    <% response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.issueEditor"); return; %>
</c:if>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Issue Editor ~ Issue Details</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<s:set var="issueForm" scope="page" value="issueAdmin"/>
<div class="container py-3" style="max-width: 680px;">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <h4 class="mb-0">
            <c:choose>
                <c:when test="${not empty issueForm.id}">Edit Issue</c:when>
                <c:otherwise>Add Issue</c:otherwise>
            </c:choose>
        </h4>
        <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/issueAdmin">Back to List</a>
    </div>

    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger py-2" role="alert">
            <c:forEach var="err" items="${actionErrors}">
                <div>${carlos:forHtml(err)}</div>
            </c:forEach>
        </div>
    </c:if>
    <c:if test="${not empty actionMessages}">
        <div class="alert alert-success py-2" role="status">
            <c:forEach var="msg" items="${actionMessages}">
                <div>${carlos:forHtml(msg)}</div>
            </c:forEach>
        </div>
    </c:if>

    <div class="card shadow-sm">
        <div class="card-body">
            <form action="${pageContext.request.contextPath}/issueAdmin" method="post">
                <input type="hidden" name="method" value="save"/>
                <input type="hidden" name="id" id="id" value="${carlos:forHtmlAttribute(issueForm.id)}"/>
                <input type="hidden" name="issueAdmin.id" value="${carlos:forHtmlAttribute(issueForm.id)}"/>

                <div class="mb-3">
                    <label for="issueAdmin.code" class="form-label fw-semibold"><fmt:message key="issueAdmin.code"/></label>
                    <input type="text" name="issueAdmin.code" id="issueAdmin.code" class="form-control"
                           value="${carlos:forHtmlAttribute(issueForm.code)}" maxlength="100" required/>
                </div>

                <div class="mb-3">
                    <label for="issueAdmin.description" class="form-label fw-semibold"><fmt:message key="issueAdmin.description"/></label>
                    <input type="text" name="issueAdmin.description" id="issueAdmin.description" class="form-control"
                           value="${carlos:forHtmlAttribute(issueForm.description)}" maxlength="255" required/>
                </div>

                <div class="mb-4">
                    <label for="issueAdmin.role" class="form-label fw-semibold"><fmt:message key="issueAdmin.role"/></label>
                    <select name="issueAdmin.role" id="issueAdmin.role" class="form-select">
                        <option value=""></option>
                        <c:forEach var="caisiRole" items="${caisiRoles}">
                            <option value="${carlos:forHtmlAttribute(caisiRole.name)}"
                                    <c:if test="${caisiRole.name == issueForm.role}">selected</c:if>>
                                ${carlos:forHtml(caisiRole.name)}
                            </option>
                        </c:forEach>
                    </select>
                </div>

                <div class="d-flex gap-2">
                    <button type="submit" name="submit" value="Save" class="btn btn-primary">Save</button>
                    <a class="btn btn-outline-secondary" href="${pageContext.request.contextPath}/issueAdmin">Cancel</a>
                </div>
            </form>
        </div>
    </div>
</div>
</body>
</html>
