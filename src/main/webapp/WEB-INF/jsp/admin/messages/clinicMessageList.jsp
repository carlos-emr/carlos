<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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
    Clinic Messages Administration: list view (Administration > System Management > Clinic Messages).
    Rendered by ClinicMessage2Action as its "list" result. Full HTML5 document so
    CsrfGuardScriptInjectionFilter injects the CSRFGuard token handler before </head>/</body>.

    @since 2026-12-13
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
<c:set var="canReadClinicMessages" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r"><c:set var="canReadClinicMessages" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.systemMessage" rights="r"><c:set var="canReadClinicMessages" value="${true}"/></security:oscarSec>
<c:if test="${not canReadClinicMessages}">
    <% response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.systemMessage"); return; %>
</c:if>
<c:set var="canWriteClinicMessages" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w"><c:set var="canWriteClinicMessages" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.systemMessage" rights="w"><c:set var="canWriteClinicMessages" value="${true}"/></security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Clinic Messages</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div class="container-fluid py-3">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Clinic Messages</h4>
            <small class="text-muted">Announcements displayed on the clinic schedule banner until expiry.</small>
        </div>
        <c:if test="${canWriteClinicMessages}">
            <a class="btn btn-primary btn-sm" href="${pageContext.request.contextPath}/ClinicMessage?method=edit">
                Add Clinic Message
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
                    <th>Message</th>
                    <c:if test="${multisiteEnabled}">
                        <th style="width: 160px;">Site</th>
                    </c:if>
                    <th style="width: 155px;">Created</th>
                    <th style="width: 155px;">Expires</th>
                    <th style="width: 95px;">Status</th>
                    <c:if test="${canWriteClinicMessages}">
                        <th style="width: 210px;" class="text-end">Actions</th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${empty clinicMessages}">
                        <tr>
                            <td colspan="${multisiteEnabled ? (canWriteClinicMessages ? 6 : 5) : (canWriteClinicMessages ? 5 : 4)}"
                                class="text-center text-muted py-4">
                                No clinic messages have been posted.
                            </td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach var="item" items="${clinicMessages}">
                            <tr>
                                <td class="text-break" style="white-space: pre-wrap;">${carlos:forHtml(item.message)}</td>
                                <c:if test="${multisiteEnabled}">
                                    <td>
                                        <c:choose>
                                            <c:when test="${empty item.siteId}">
                                                <span class="badge text-bg-secondary">All Clinics</span>
                                            </c:when>
                                            <c:otherwise>
                                                ${carlos:forHtml(siteNames[item.siteId])}
                                            </c:otherwise>
                                        </c:choose>
                                    </td>
                                </c:if>
                                <td><fmt:formatDate value="${item.creationDate}" pattern="yyyy-MM-dd HH:mm"/></td>
                                <td><fmt:formatDate value="${item.expiryDate}" pattern="yyyy-MM-dd HH:mm"/></td>
                                <td>
                                    <c:choose>
                                        <c:when test="${item.active}">
                                            <span class="badge text-bg-success">Active</span>
                                        </c:when>
                                        <c:otherwise>
                                            <span class="badge text-bg-secondary">Expired</span>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <c:if test="${canWriteClinicMessages}">
                                    <td class="text-end text-nowrap">
                                        <a class="btn btn-outline-primary btn-sm"
                                           href="${pageContext.request.contextPath}/ClinicMessage?method=edit&amp;id=${carlos:forHtmlAttribute(item.id)}">
                                            Edit
                                        </a>
                                        <c:if test="${item.active}">
                                            <form action="${pageContext.request.contextPath}/ClinicMessage" method="post" class="d-inline">
                                                <input type="hidden" name="method" value="expire"/>
                                                <input type="hidden" name="id" value="${carlos:forHtmlAttribute(item.id)}"/>
                                                <button type="submit" class="btn btn-outline-warning btn-sm">Expire Now</button>
                                            </form>
                                        </c:if>
                                        <form action="${pageContext.request.contextPath}/ClinicMessage" method="post" class="d-inline"
                                              onsubmit="return confirm('Delete this clinic message?');">
                                            <input type="hidden" name="method" value="delete"/>
                                            <input type="hidden" name="id" value="${carlos:forHtmlAttribute(item.id)}"/>
                                            <button type="submit" class="btn btn-outline-danger btn-sm">Delete</button>
                                        </form>
                                    </td>
                                </c:if>
                            </tr>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
                </tbody>
            </table>
        </div>
    </div>
</div>
</body>
</html>
