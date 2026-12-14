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
    Clinical Programs Administration: create/edit program and manage assigned staff.
    Full HTML5 document so CsrfGuardScriptInjectionFilter injects CSRFGuard tokens.

    @since 2026-12-13
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/struts-tags" prefix="s" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<c:set var="canWriteProgramAdmin" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_admin" rights="w"><c:set var="canWriteProgramAdmin" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="${roleName$}" objectName="_admin.programs" rights="w"><c:set var="canWriteProgramAdmin" value="${true}"/></security:oscarSec>
<c:if test="${not canWriteProgramAdmin}">
    <c:redirect url="/securityError?type=_admin.programs"/>
</c:if>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Clinical Program Details</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<s:set var="progForm" scope="page" value="programForm"/>
<div class="container py-3" style="max-width: 860px;">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <h4 class="mb-0">
            <c:choose>
                <c:when test="${not empty progForm.id}">Edit Clinical Program</c:when>
                <c:otherwise>New Clinical Program</c:otherwise>
            </c:choose>
        </h4>
        <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/programs/ProgramAdmin">Back to Programs</a>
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

    <div class="card shadow-sm mb-4">
        <div class="card-header fw-semibold">Program Configuration</div>
        <div class="card-body">
            <form action="${pageContext.request.contextPath}/programs/ProgramAdmin" method="post">
                <input type="hidden" name="method" value="save"/>
                <input type="hidden" name="programForm.id" value="${carlos:forHtmlAttribute(progForm.id)}"/>

                <div class="row g-3">
                    <div class="col-md-8">
                        <label for="progName" class="form-label fw-semibold">Program Name</label>
                        <input id="progName" type="text" name="programForm.name" class="form-control" maxlength="120"
                               value="${carlos:forHtmlAttribute(progForm.name)}" required/>
                    </div>
                    <div class="col-md-4">
                        <label for="progCapacity" class="form-label fw-semibold">Capacity (optional)</label>
                        <input id="progCapacity" type="number" min="1" name="programForm.capacity" class="form-control"
                               value="${carlos:forHtmlAttribute(progForm.capacity)}" placeholder="Unlimited"/>
                    </div>
                    <div class="col-12">
                        <label for="progDesc" class="form-label fw-semibold">Description</label>
                        <textarea id="progDesc" name="programForm.description" class="form-control" rows="2" maxlength="2000">${carlos:forHtml(progForm.description)}</textarea>
                    </div>

                    <c:if test="${multisiteEnabled}">
                        <div class="col-md-6">
                            <label for="progSiteId" class="form-label fw-semibold">Site</label>
                            <select id="progSiteId" name="programForm.siteId" class="form-select">
                                <c:if test="${not siteRestricted}">
                                    <option value="" <c:if test="${empty progForm.siteId}">selected</c:if>>All Clinics</option>
                                </c:if>
                                <c:if test="${not empty inactiveSelectedSite}">
                                    <option value="${carlos:forHtmlAttribute(inactiveSelectedSite.siteId)}" selected>
                                        ${carlos:forHtml(inactiveSelectedSite.name)} (Inactive)
                                    </option>
                                </c:if>
                                <c:forEach var="site" items="${availableSites}">
                                    <option value="${carlos:forHtmlAttribute(site.siteId)}"
                                            <c:if test="${progForm.siteId == site.siteId}">selected</c:if>>
                                        ${carlos:forHtml(site.name)}
                                    </option>
                                </c:forEach>
                            </select>
                        </div>
                    </c:if>

                    <div class="col-md-6">
                        <label for="progDefaultLead" class="form-label fw-semibold">Default Lead Provider (optional)</label>
                        <select id="progDefaultLead" name="programForm.defaultLeadProviderNo" class="form-select">
                            <option value="">-- None --</option>
                            <c:forEach var="prov" items="${activeProviders}">
                                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                                        <c:if test="${progForm.defaultLeadProviderNo == prov.providerNo}">selected</c:if>>
                                    ${carlos:forHtml(prov.formattedName)} (${carlos:forHtml(prov.providerNo)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>

                    <div class="col-md-4">
                        <div class="form-check mt-2">
                            <input id="progWaitlist" class="form-check-input" type="checkbox" name="programForm.waitlistEnabled" value="true"
                                   <c:if test="${progForm.waitlistEnabled}">checked</c:if>/>
                            <input type="hidden" id="__checkbox_progWaitlist" name="__checkbox_programForm.waitlistEnabled" value="true"/>
                            <label class="form-check-label" for="progWaitlist">Enable Waitlist Queue</label>
                        </div>
                        <div class="form-text">When a confidential program is full, referrals from non-staff wait for staff review even if this option is off.</div>
                    </div>
                    <div class="col-md-4">
                        <div class="form-check mt-2">
                            <input id="progConfidential" class="form-check-input" type="checkbox" name="programForm.confidential" value="true"
                                   <c:if test="${progForm.confidential}">checked</c:if>/>
                            <input type="hidden" id="__checkbox_progConfidential" name="__checkbox_programForm.confidential" value="true"/>
                            <label class="form-check-label" for="progConfidential">Confidential Program</label>
                        </div>
                        <div class="form-text">Restricts waitlist &amp; chart details to assigned staff; disables Ticklers.</div>
                    </div>
                    <div class="col-md-4">
                        <div class="form-check mt-2">
                            <input id="progActive" class="form-check-input" type="checkbox" name="programForm.active" value="true"
                                   <c:if test="${progForm.active}">checked</c:if>/>
                            <input type="hidden" id="__checkbox_progActive" name="__checkbox_programForm.active" value="true"/>
                            <label class="form-check-label" for="progActive">Active</label>
                        </div>
                    </div>
                </div>

                <div class="mt-4 d-flex gap-2">
                    <button type="submit" class="btn btn-primary">Save Program</button>
                    <a class="btn btn-outline-secondary" href="${pageContext.request.contextPath}/programs/ProgramAdmin">Cancel</a>
                </div>
            </form>
        </div>
    </div>

    <c:if test="${not empty progForm.id}">
        <div class="card shadow-sm">
            <div class="card-header fw-semibold">Assigned Program Staff</div>
            <div class="card-body">
                <form action="${pageContext.request.contextPath}/programs/ProgramAdmin" method="post" class="row g-2 align-items-end mb-3">
                    <input type="hidden" name="method" value="addStaff"/>
                    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(progForm.id)}"/>
                    <div class="col-md-7">
                        <label for="staffProviderNo" class="form-label small fw-semibold">Add Provider to Program</label>
                        <select id="staffProviderNo" name="staffProviderNo" class="form-select form-select-sm" required>
                            <option value="">-- Select Provider --</option>
                            <c:forEach var="prov" items="${activeProviders}">
                                <option value="${carlos:forHtmlAttribute(prov.providerNo)}">
                                    ${carlos:forHtml(prov.formattedName)} (${carlos:forHtml(prov.providerNo)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-md-3">
                        <div class="form-check mb-1">
                            <input id="staffIsLead" class="form-check-input" type="checkbox" name="staffIsLead" value="true"/>
                            <label class="form-check-label small" for="staffIsLead">Program Lead</label>
                        </div>
                    </div>
                    <div class="col-md-2">
                        <button type="submit" class="btn btn-outline-primary btn-sm w-100">Add Staff</button>
                    </div>
                </form>

                <table class="table table-sm table-striped align-middle mb-0">
                    <thead>
                    <tr>
                        <th>Provider</th>
                        <th style="width: 110px;">Role</th>
                        <th style="width: 120px;" class="text-end">Action</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:choose>
                        <c:when test="${empty programStaff}">
                            <tr><td colspan="3" class="text-muted text-center py-3">No staff assigned to this program.</td></tr>
                        </c:when>
                        <c:otherwise>
                            <c:forEach var="member" items="${programStaff}">
                                <tr>
                                    <td>${carlos:forHtml(providerNames[member.providerNo])} (<code>${carlos:forHtml(member.providerNo)}</code>)</td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${member.lead}"><span class="badge text-bg-primary">Lead</span></c:when>
                                            <c:otherwise><span class="badge text-bg-secondary">Staff</span></c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td class="text-end">
                                        <form action="${pageContext.request.contextPath}/programs/ProgramAdmin" method="post" class="d-inline">
                                            <input type="hidden" name="method" value="removeStaff"/>
                                            <input type="hidden" name="id" value="${carlos:forHtmlAttribute(progForm.id)}"/>
                                            <input type="hidden" name="staffProviderNo" value="${carlos:forHtmlAttribute(member.providerNo)}"/>
                                            <button type="submit" class="btn btn-outline-danger btn-sm">Remove</button>
                                        </form>
                                    </td>
                                </tr>
                            </c:forEach>
                        </c:otherwise>
                    </c:choose>
                    </tbody>
                </table>
            </div>
        </div>
    </c:if>
</div>
</body>
</html>
