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
    Programs & Waitlist Queue View.
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens.

    @since 2026-12-13
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<c:set var="canReadProgram" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_program" rights="r"><c:set var="canReadProgram" value="${true}"/></security:oscarSec>
<c:if test="${not canReadProgram}">
    <c:redirect url="/securityError?type=_program"/>
</c:if>
<c:set var="canWriteProgram" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_program" rights="w"><c:set var="canWriteProgram" value="${true}"/></security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Programs &amp; Waitlist</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<div class="container-fluid py-3">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <div>
            <h4 class="mb-0">Programs &amp; Waitlist</h4>
            <small class="text-muted">Manage clinical program referrals, waitlist priorities, active enrollments, and discharges.</small>
        </div>
        <div class="d-flex gap-2">
            <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/programs/ProgramReport">
                Activity &amp; Waitlist Report
            </a>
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

    <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="get" class="card card-body shadow-sm mb-3">
        <div class="row g-2 align-items-end">
            <div class="col-md-4">
                <label for="filterProgramId" class="form-label small fw-semibold">Program</label>
                <select id="filterProgramId" name="programId" class="form-select form-select-sm">
                    <option value="">All Accessible Programs</option>
                    <c:forEach var="prog" items="${accessiblePrograms}">
                        <option value="${carlos:forHtmlAttribute(prog.id)}"
                                <c:if test="${selectedProgramId == prog.id}">selected</c:if>>
                            ${carlos:forHtml(prog.name)}
                            <c:if test="${prog.confidential}"> [Confidential]</c:if>
                            <c:if test="${not prog.active}"> (Inactive)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </div>
            <div class="col-md-3">
                <label for="filterStatus" class="form-label small fw-semibold">Status</label>
                <select id="filterStatus" name="status" class="form-select form-select-sm">
                    <option value="ACTIVE" <c:if test="${selectedStatus == 'ACTIVE'}">selected</c:if>>All Active (Waitlisted / On Hold / Enrolled)</option>
                    <option value="WAITLISTED" <c:if test="${selectedStatus == 'WAITLISTED'}">selected</c:if>>Waitlisted</option>
                    <option value="ON_HOLD" <c:if test="${selectedStatus == 'ON_HOLD'}">selected</c:if>>On Hold</option>
                    <option value="ENROLLED" <c:if test="${selectedStatus == 'ENROLLED'}">selected</c:if>>Enrolled</option>
                    <option value="COMPLETED" <c:if test="${selectedStatus == 'COMPLETED'}">selected</c:if>>Completed</option>
                    <option value="DECLINED" <c:if test="${selectedStatus == 'DECLINED'}">selected</c:if>>Declined</option>
                    <option value="WITHDRAWN" <c:if test="${selectedStatus == 'WITHDRAWN'}">selected</c:if>>Withdrawn</option>
                </select>
            </div>
            <div class="col-md-3">
                <label for="filterAssigned" class="form-label small fw-semibold">Assigned Provider</label>
                <select id="filterAssigned" name="assignedProviderNo" class="form-select form-select-sm">
                    <option value="">Any Provider</option>
                    <option value="ME" <c:if test="${selectedAssignedProviderNo == 'ME'}">selected</c:if>>Assigned to Me</option>
                    <c:forEach var="prov" items="${activeProviders}">
                        <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                                <c:if test="${selectedAssignedProviderNo == prov.providerNo}">selected</c:if>>
                            ${carlos:forHtml(prov.formattedName)}
                        </option>
                    </c:forEach>
                </select>
            </div>
            <div class="col-md-2">
                <button type="submit" class="btn btn-primary btn-sm w-100">Filter</button>
            </div>
        </div>
    </form>

    <div class="card shadow-sm">
        <div class="table-responsive">
            <table class="table table-striped table-hover align-middle mb-0">
                <thead class="table-light">
                <tr>
                    <th>Program</th>
                    <th>Patient</th>
                    <th style="width: 95px;">Priority</th>
                    <th style="width: 105px;">Status</th>
                    <th style="width: 100px;">Wait Days</th>
                    <th>Assigned</th>
                    <th>Reason</th>
                    <c:if test="${canWriteProgram}">
                        <th style="width: 280px;" class="text-end">Actions</th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${empty referrals}">
                        <tr>
                            <td colspan="${canWriteProgram ? 8 : 7}" class="text-center text-muted py-4">
                                No matching program referrals found.
                            </td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach var="row" items="${referrals}">
                            <tr>
                                <td>
                                    <div class="fw-semibold">${carlos:forHtml(row.programName)}</div>
                                    <c:if test="${row.atCapacity}">
                                        <span class="badge text-bg-warning">Enrolled: ${row.enrolledCount} / ${row.capacity} (At Capacity)</span>
                                    </c:if>
                                </td>
                                <td>
                                    <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forHtmlAttribute(row.referral.demographicNo)}"
                                       target="_blank" rel="noopener">
                                        ${carlos:forHtml(row.patientName)}
                                    </a>
                                    <div class="small text-muted">#${carlos:forHtml(row.referral.demographicNo)}</div>
                                </td>
                                <td>
                                    <c:choose>
                                        <c:when test="${row.referral.priority == 'URGENT'}"><span class="badge text-bg-danger">Urgent</span></c:when>
                                        <c:when test="${row.referral.priority == 'PRIORITY'}"><span class="badge text-bg-warning">Priority</span></c:when>
                                        <c:otherwise><span class="badge text-bg-secondary">Routine</span></c:otherwise>
                                    </c:choose>
                                </td>
                                <td>
                                    <span class="badge text-bg-primary">${carlos:forHtml(row.referral.status)}</span>
                                </td>
                                <td>${row.waitDays} d</td>
                                <td>
                                    ${carlos:forHtml(row.assignedProviderName)}
                                    <c:if test="${row.reassignmentNeeded}">
                                        <div><span class="badge text-bg-warning">Reassign</span></div>
                                    </c:if>
                                </td>
                                <td class="small text-break">
                                    ${carlos:forHtml(row.referral.reason)}
                                    <c:if test="${not empty row.referral.notes}">
                                        <details class="mt-1">
                                            <summary class="text-primary" style="cursor:pointer;">Referral Notes</summary>
                                            <div class="mt-1 p-2 bg-light border rounded" style="white-space:pre-wrap;">${carlos:forHtml(row.referral.notes)}</div>
                                        </details>
                                    </c:if>
                                </td>
                                <c:if test="${canWriteProgram}">
                                    <td class="text-end text-nowrap">
                                        <c:if test="${row.referral.status == 'WAITLISTED' or row.referral.status == 'ON_HOLD'}">
                                            <c:if test="${row.programActive}">
                                                <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline"
                                                      <c:if test="${row.atCapacity}">onsubmit="return confirm('This program is currently at capacity (' + '${row.enrolledCount}/${row.capacity}' + '). Enroll patient anyway?');"</c:if>>
                                                    <input type="hidden" name="method" value="enroll"/>
                                                    <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                    <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                    <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                    <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                    <c:if test="${row.atCapacity}"><input type="hidden" name="confirmOverCapacity" value="true"/></c:if>
                                                    <button type="submit" class="btn btn-success btn-sm">Enroll</button>
                                                </form>
                                            </c:if>
                                            <c:choose>
                                                <c:when test="${row.referral.status == 'WAITLISTED'}">
                                                    <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                        <input type="hidden" name="method" value="hold"/>
                                                        <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                        <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                        <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                        <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                        <button type="submit" class="btn btn-outline-secondary btn-sm">Hold</button>
                                                    </form>
                                                </c:when>
                                                <c:otherwise>
                                                    <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                        <input type="hidden" name="method" value="resume"/>
                                                        <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                        <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                        <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                        <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                        <button type="submit" class="btn btn-outline-info btn-sm">Resume</button>
                                                    </form>
                                                </c:otherwise>
                                            </c:choose>
                                            <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                <input type="hidden" name="method" value="decline"/>
                                                <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                <button type="submit" class="btn btn-outline-danger btn-sm">Decline</button>
                                            </form>
                                            <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                <input type="hidden" name="method" value="withdraw"/>
                                                <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                <button type="submit" class="btn btn-outline-dark btn-sm">Withdraw</button>
                                            </form>
                                        </c:if>
                                        <c:if test="${row.referral.status == 'ENROLLED'}">
                                            <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                <input type="hidden" name="method" value="complete"/>
                                                <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                <button type="submit" class="btn btn-primary btn-sm">Complete</button>
                                            </form>
                                            <form action="${pageContext.request.contextPath}/programs/ProgramWaitlist" method="post" class="d-inline">
                                                <input type="hidden" name="method" value="withdraw"/>
                                                <input type="hidden" name="referralId" value="${carlos:forHtmlAttribute(row.referral.id)}"/>
                                                <c:if test="${not empty selectedProgramId}"><input type="hidden" name="programId" value="${carlos:forHtmlAttribute(selectedProgramId)}"/></c:if>
                                                <c:if test="${not empty selectedStatus}"><input type="hidden" name="status" value="${carlos:forHtmlAttribute(selectedStatus)}"/></c:if>
                                                <c:if test="${not empty selectedAssignedProviderNo}"><input type="hidden" name="assignedProviderNo" value="${carlos:forHtmlAttribute(selectedAssignedProviderNo)}"/></c:if>
                                                <button type="submit" class="btn btn-outline-dark btn-sm">Withdraw</button>
                                            </form>
                                        </c:if>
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
