<%--

    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Issue Editor: add/edit issue form (Administration > eChart > Issue Editor).

    Shown by IssueAdminController for a new issue, for a stored one and when a save is refused.
    The form posts to issueAdminSave.

    This page MUST stay a full HTML document (<head> and <body>). The page is loaded
    as its own document in the Administration panel's iframe, and
    CsrfGuardScriptInjectionFilter only adds the CSRFGuard client before </head> or
    </body>; a response with neither is treated as a fragment and gets nothing.

    @since 2006-11-30
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<c:set var="canWriteIssueEditor" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_admin" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="${roleName$}" objectName="_admin.issueEditor" rights="w"><c:set var="canWriteIssueEditor" value="${true}"/></security:oscarSec>
<c:if test="${not canWriteIssueEditor}">
    <c:redirect url="/securityError?type=_admin.issueEditor"/>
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
<div class="container py-3" style="max-width: 680px;">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <h4 class="mb-0">
            <c:choose>
                <c:when test="${not empty issueAdmin.id}">Edit Issue</c:when>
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
            <form action="${pageContext.request.contextPath}/issueAdminSave" method="post">
                <input type="hidden" name="id" value="${carlos:forHtmlAttribute(issueAdmin.id)}"/>
                <c:if test="${submissionToken != null}">
                    <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(submissionToken)}"/>
                </c:if>

                <div class="mb-3">
                    <label for="issueCode" class="form-label fw-semibold"><fmt:message key="issueAdmin.code"/></label>
                    <input type="text" name="code" id="issueCode" class="form-control"
                           value="${carlos:forHtmlAttribute(issueAdmin.code)}" maxlength="20" required/>
                </div>

                <div class="mb-3">
                    <label for="issueDescription" class="form-label fw-semibold"><fmt:message key="issueAdmin.description"/></label>
                    <input type="text" name="description" id="issueDescription" class="form-control"
                           value="${carlos:forHtmlAttribute(issueAdmin.description)}" maxlength="255" required/>
                </div>

                <div class="mb-4">
                    <label for="issueRole" class="form-label fw-semibold"><fmt:message key="issueAdmin.role"/></label>
                    <select name="role" id="issueRole" class="form-select" required>
                        <option value="" disabled <c:if test="${empty issueAdmin.role}">selected</c:if>>-- Select Role --</option>
                        <c:forEach var="role" items="${roles}">
                            <option value="${carlos:forHtmlAttribute(role)}"
                                    <c:if test="${role == issueAdmin.role}">selected</c:if>>
                                ${carlos:forHtml(role)}
                            </option>
                        </c:forEach>
                    </select>
                </div>

                <div class="d-flex gap-2">
                    <button type="submit" class="btn btn-primary">Save</button>
                    <a class="btn btn-outline-secondary" href="${pageContext.request.contextPath}/issueAdmin">Cancel</a>
                </div>
            </form>
        </div>
    </div>
</div>
</body>
</html>
