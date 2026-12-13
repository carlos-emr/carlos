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
    Clinical Programs Administration: list view (Administration > System Management > Clinical Programs).
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens before </head>/</body>.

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
<c:set var="canReadProgramAdmin" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r"><c:set var="canReadProgramAdmin" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.programs" rights="r"><c:set var="canReadProgramAdmin" value="${true}"/></security:oscarSec>
<c:if test="${not canReadProgramAdmin}">
    <% response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.programs"); return; %>
</c:if>
<c:set var="canWriteProgramAdmin" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w"><c:set var="canWriteProgramAdmin" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.programs" rights="w"><c:set var="canWriteProgramAdmin" value="${true}"/></security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Clinical Programs</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div class="container-fluid py-3">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Clinical Programs</h4>
            <small class="text-muted">Configure clinic-run clinical programs, capacity, waitlists, confidentiality, and assigned staff.</small>
        </div>
        <div class="d-flex gap-2">
            <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/programs/ProgramReport">
                Activity &amp; Waitlist Report
            </a>
            <c:if test="${canWriteProgramAdmin}">
                <a class="btn btn-primary btn-sm" href="${pageContext.request.contextPath}/programs/ProgramAdmin?method=edit">
                    Add Program
                </a>
            </c:if>
        </div>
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
                    <th>Program</th>
                    <c:if test="${multisiteEnabled}">
                        <th>Site</th>
                    </c:if>
                    <th style="width: 120px;">Enrolled / Cap</th>
                    <th style="width: 100px;">Waitlist</th>
                    <th style="width: 115px;">Privacy</th>
                    <th style="width: 95px;">Status</th>
                    <c:if test="${canWriteProgramAdmin}">
                        <th style="width: 210px;" class="text-end">Actions</th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${empty programs}">
                        <tr>
                            <td colspan="${multisiteEnabled ? (canWriteProgramAdmin ? 7 : 6) : (canWriteProgramAdmin ? 6 : 5)}"
                                class="text-center text-muted py-4">
                                No clinical programs configured yet.
                            </td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach var="prog" items="${programs}">
                            <tr>
                                <td>
                                    <div class="fw-semibold">${carlos:forHtml(prog.name)}</div>
                                    <c:if test="${not empty prog.description}">
                                        <small class="text-muted">${carlos:forHtml(prog.description)}</small>
                                    </c:if>
                                </td>
                                <c:if test="${multisiteEnabled}">
                                    <td>
                                        <c:choose>
                                            <c:when test="${empty prog.siteId}">
                                                <span class="badge text-bg-secondary">All Clinics</span>
                                            </c:when>
                                            <c:otherwise>
                                                ${carlos:forHtml(siteNames[prog.siteId])}
                                            </c:otherwise>
                                        </c:choose>
                                    </td>
                                </c:if>
                                <td>
                                    ${enrolledCounts[prog.id] != null ? enrolledCounts[prog.id] : 0}
                                    <c:choose>
                                        <c:when test="${not empty prog.capacity}"> / ${prog.capacity}</c:when>
                                        <c:otherwise> / &infin;</c:otherwise>
                                    </c:choose>
                                </td>
                                <td>
                                    <c:choose>
                                        <c:when test="${prog.waitlistEnabled}">
                                            <span class="badge text-bg-info">Enabled</span>
                                        </c:when>
                                        <c:otherwise>
                                            <span class="badge text-bg-light text-dark border">Disabled</span>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td>
                                    <c:choose>
                                        <c:when test="${prog.confidential}">
                                            <span class="badge text-bg-warning">Confidential</span>
                                        </c:when>
                                        <c:otherwise>
                                            <span class="badge text-bg-light text-dark border">Standard</span>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td>
                                    <c:choose>
                                        <c:when test="${prog.active}">
                                            <span class="badge text-bg-success">Active</span>
                                        </c:when>
                                        <c:otherwise>
                                            <span class="badge text-bg-secondary">Inactive</span>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <c:if test="${canWriteProgramAdmin}">
                                    <td class="text-end text-nowrap">
                                        <a class="btn btn-outline-primary btn-sm"
                                           href="${pageContext.request.contextPath}/programs/ProgramAdmin?method=edit&amp;id=${carlos:forHtmlAttribute(prog.id)}">
                                            Edit &amp; Staff
                                        </a>
                                        <c:choose>
                                            <c:when test="${prog.active}">
                                                <form action="${pageContext.request.contextPath}/programs/ProgramAdmin" method="post" class="d-inline">
                                                    <input type="hidden" name="method" value="deactivate"/>
                                                    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(prog.id)}"/>
                                                    <button type="submit" class="btn btn-outline-warning btn-sm">Deactivate</button>
                                                </form>
                                            </c:when>
                                            <c:otherwise>
                                                <form action="${pageContext.request.contextPath}/programs/ProgramAdmin" method="post" class="d-inline">
                                                    <input type="hidden" name="method" value="activate"/>
                                                    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(prog.id)}"/>
                                                    <button type="submit" class="btn btn-outline-success btn-sm">Activate</button>
                                                </form>
                                            </c:otherwise>
                                        </c:choose>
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
