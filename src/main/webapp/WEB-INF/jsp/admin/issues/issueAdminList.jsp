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
    Issue Editor: issue list view (Administration > eChart > Issue Editor).
    Rendered by IssueAdmin2Action (route issueAdmin) as its "list" result.
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens.

    @since 2006-11-30
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<c:set var="canReadIssueEditor" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r"><c:set var="canReadIssueEditor" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.issueEditor" rights="r"><c:set var="canReadIssueEditor" value="${true}"/></security:oscarSec>
<c:if test="${not canReadIssueEditor}">
    <% response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.issueEditor"); return; %>
</c:if>
<c:set var="canWriteIssueEditor" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.issueEditor" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Issue Editor</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div class="container-fluid py-3">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Issue Editor</h4>
            <small class="text-muted">Manage clinical encounter issues. System coding standards (ICD9, SNOMED) are read-only.</small>
        </div>
        <c:if test="${canWriteIssueEditor}">
            <a class="btn btn-primary btn-sm" href="${pageContext.request.contextPath}/issueAdmin?method=edit">
                Add Issue
            </a>
        </c:if>
    </div>

    <c:if test="${not empty actionMessages}">
        <div class="alert alert-success py-2" role="status">
            <c:forEach var="msg" items="${actionMessages}">
                <div>${carlos:forHtml(msg)}</div>
            </c:forEach>
        </div>
    </c:if>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger py-2" role="alert">
            <c:forEach var="err" items="${actionErrors}">
                <div>${carlos:forHtml(err)}</div>
            </c:forEach>
        </div>
    </c:if>

    <div class="card shadow-sm">
        <div class="table-responsive">
            <table class="table table-striped table-hover align-middle mb-0">
                <thead class="table-light">
                <tr>
                    <th style="width: 180px;"><fmt:message key="issueAdmin.code"/></th>
                    <th><fmt:message key="issueAdmin.description"/></th>
                    <th style="width: 160px;"><fmt:message key="issueAdmin.role"/></th>
                    <th style="width: 130px;">Type</th>
                    <c:if test="${canWriteIssueEditor}">
                        <th style="width: 100px;" class="text-end">Action</th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="issueAdmin" items="${issueAdmins}">
                    <tr>
                        <td><code>${carlos:forHtml(issueAdmin.code)}</code></td>
                        <td>${carlos:forHtml(issueAdmin.description)}</td>
                        <td>${carlos:forHtml(issueAdmin.role)}</td>
                        <td>
                            <c:choose>
                                <c:when test="${issueAdmin.type == 'userDefined'}">
                                    <span class="badge text-bg-primary">Custom</span>
                                </c:when>
                                <c:otherwise>
                                    <span class="badge text-bg-secondary">${carlos:forHtml(issueAdmin.type)}</span>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <c:if test="${canWriteIssueEditor}">
                            <td class="text-end">
                                <c:if test="${issueAdmin.type == 'userDefined'}">
                                    <a class="btn btn-outline-primary btn-sm"
                                       href="${pageContext.request.contextPath}/issueAdmin?method=edit&amp;id=${carlos:forHtmlAttribute(issueAdmin.id)}">
                                        Edit
                                    </a>
                                </c:if>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>
    </div>
</div>
</body>
</html>
