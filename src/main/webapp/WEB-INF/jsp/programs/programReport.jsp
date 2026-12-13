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
    Clinical Program Activity & Waitlist Aggregate Report.
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens.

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
<c:set var="canViewProgramReport" value="${false}"/>
<security:oscarSec roleName="<%=roleName$%>" objectName="_program" rights="r"><c:set var="canViewProgramReport" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r"><c:set var="canViewProgramReport" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.programs" rights="r"><c:set var="canViewProgramReport" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.reporting" rights="r"><c:set var="canViewProgramReport" value="${true}"/></security:oscarSec>
<c:if test="${not canViewProgramReport}">
    <% response.sendRedirect(request.getContextPath() + "/securityError?type=_program"); return; %>
</c:if>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Program Activity &amp; Waitlist Report</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div class="container-fluid py-3">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Program Activity &amp; Waitlist Report</h4>
            <small class="text-muted">Aggregate referral, waitlist, enrollment, completion, and wait-time statistics (small cells &lt;5 suppressed on confidential programs).</small>
        </div>
        <a class="btn btn-outline-success btn-sm"
           href="${pageContext.request.contextPath}/programs/ProgramReport?method=exportCsv&amp;startDate=${carlos:forUriComponent(startDate)}&amp;endDate=${carlos:forUriComponent(endDate)}&amp;programId=${carlos:forUriComponent(selectedProgramId)}">
            Export CSV
        </a>
    </div>

    <form action="${pageContext.request.contextPath}/programs/ProgramReport" method="get" class="card card-body shadow-sm mb-3">
        <div class="row g-2 align-items-end">
            <div class="col-md-3">
                <label for="reportStartDate" class="form-label small fw-semibold">From Date</label>
                <input id="reportStartDate" type="date" name="startDate" class="form-control form-control-sm"
                       value="${carlos:forHtmlAttribute(startDate)}"/>
            </div>
            <div class="col-md-3">
                <label for="reportEndDate" class="form-label small fw-semibold">To Date</label>
                <input id="reportEndDate" type="date" name="endDate" class="form-control form-control-sm"
                       value="${carlos:forHtmlAttribute(endDate)}"/>
            </div>
            <div class="col-md-4">
                <label for="reportProgramId" class="form-label small fw-semibold">Program</label>
                <select id="reportProgramId" name="programId" class="form-select form-select-sm">
                    <option value="">All Accessible Programs</option>
                    <c:forEach var="prog" items="${accessiblePrograms}">
                        <option value="${carlos:forHtmlAttribute(prog.id)}"
                                <c:if test="${selectedProgramId == prog.id}">selected</c:if>>
                            ${carlos:forHtml(prog.name)}
                        </option>
                    </c:forEach>
                </select>
            </div>
            <div class="col-md-2">
                <button type="submit" class="btn btn-primary btn-sm w-100">Run Report</button>
            </div>
        </div>
    </form>

    <div class="card shadow-sm">
        <div class="table-responsive">
            <table class="table table-striped table-hover align-middle mb-0">
                <thead class="table-light">
                <tr>
                    <th>Program</th>
                    <th class="text-end">Referrals</th>
                    <th class="text-end">Waitlisted</th>
                    <th class="text-end">On Hold</th>
                    <th class="text-end">Enrolled</th>
                    <th class="text-end">Completed</th>
                    <th class="text-end">Declined</th>
                    <th class="text-end">Withdrawn</th>
                    <th class="text-end">Avg Wait (d)</th>
                    <th class="text-end">Median Wait (d)</th>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${empty reportRows}">
                        <tr>
                            <td colspan="10" class="text-center text-muted py-4">No program activity recorded for this range.</td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach var="row" items="${reportRows}">
                            <tr>
                                <td class="fw-semibold">${carlos:forHtml(row.programName)}</td>
                                <td class="text-end">${carlos:forHtml(row.totalReferralsDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.waitlistedDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.onHoldDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.enrolledDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.completedDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.declinedDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.withdrawnDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.avgWaitDaysDisplay)}</td>
                                <td class="text-end">${carlos:forHtml(row.medianWaitDaysDisplay)}</td>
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
