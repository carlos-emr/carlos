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
    Clinic Messages Administration: add/edit form.
    Rendered by ClinicMessage2Action as its "edit" result. Full HTML5 document so
    CsrfGuardScriptInjectionFilter injects CSRFGuard tokens before </head>/</body>.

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
<c:set var="canWriteClinicMessages" value="${false}"/>
<security:oscarSec roleName="${roleName$}" objectName="_admin" rights="w"><c:set var="canWriteClinicMessages" value="${true}"/></security:oscarSec>
<security:oscarSec roleName="${roleName$}" objectName="_admin.systemMessage" rights="w"><c:set var="canWriteClinicMessages" value="${true}"/></security:oscarSec>
<c:if test="${not canWriteClinicMessages}">
    <c:redirect url="/securityError?type=_admin.systemMessage"/>
</c:if>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title>Clinic Message Details</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<s:set var="msgForm" scope="page" value="clinicMessage"/>
<div class="container py-3" style="max-width: 720px;">
    <div class="d-flex justify-content-between align-items-center mb-3">
        <h4 class="mb-0">
            <c:choose>
                <c:when test="${not empty msgForm.id}">Edit Clinic Message</c:when>
                <c:otherwise>New Clinic Message</c:otherwise>
            </c:choose>
        </h4>
        <a class="btn btn-outline-secondary btn-sm" href="${pageContext.request.contextPath}/ClinicMessage">Back to List</a>
    </div>

    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger py-2" role="alert">
            <c:forEach var="err" items="${actionErrors}">
                <div>${carlos:forHtml(err)}</div>
            </c:forEach>
        </div>
    </c:if>

    <div class="card shadow-sm">
        <div class="card-body">
            <form action="${pageContext.request.contextPath}/ClinicMessage" method="post">
                <input type="hidden" name="method" value="save"/>
                <input type="hidden" name="clinicMessage.id" value="${carlos:forHtmlAttribute(msgForm.id)}"/>

                <div class="mb-3">
                    <label for="clinicMessageText" class="form-label fw-semibold">Message</label>
                    <textarea id="clinicMessageText" name="clinicMessage.message" class="form-control" rows="4"
                              maxlength="4000" required>${carlos:forHtml(msgForm.message)}</textarea>
                    <div class="form-text">Plain text only (no patient health information). Shown on the schedule banner until expiry.</div>
                </div>

                <c:if test="${multisiteEnabled}">
                    <div class="mb-3">
                        <label for="clinicMessageSiteId" class="form-label fw-semibold">Site</label>
                        <select id="clinicMessageSiteId" name="clinicMessage.siteId" class="form-select">
                            <c:if test="${not siteRestricted}">
                                <option value="" <c:if test="${empty msgForm.siteId}">selected</c:if>>All Clinics</option>
                            </c:if>
                            <c:if test="${not empty inactiveSelectedSite}">
                                <option value="${carlos:forHtmlAttribute(inactiveSelectedSite.siteId)}" selected>
                                    ${carlos:forHtml(inactiveSelectedSite.name)} (Inactive)
                                </option>
                            </c:if>
                            <c:forEach var="site" items="${availableSites}">
                                <option value="${carlos:forHtmlAttribute(site.siteId)}"
                                        <c:if test="${msgForm.siteId == site.siteId}">selected</c:if>>
                                    ${carlos:forHtml(site.name)}
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                </c:if>

                <div class="row g-3 mb-4">
                    <div class="col-sm-6">
                        <label for="clinicMessageExpiryDate" class="form-label fw-semibold">Expiry Date</label>
                        <input id="clinicMessageExpiryDate" type="date" name="clinicMessage.expiryDate" class="form-control"
                               value="${carlos:forHtmlAttribute(msgForm.expiryDate)}" required/>
                    </div>
                    <div class="col-sm-6">
                        <label for="clinicMessageExpiryTime" class="form-label fw-semibold">Expiry Time (24h)</label>
                        <input id="clinicMessageExpiryTime" type="time" name="clinicMessage.expiryTime" class="form-control"
                               value="${carlos:forHtmlAttribute(msgForm.expiryTime)}" required/>
                    </div>
                </div>

                <div class="d-flex gap-2">
                    <button type="submit" class="btn btn-primary">Save Message</button>
                    <a class="btn btn-outline-secondary" href="${pageContext.request.contextPath}/ClinicMessage">Cancel</a>
                </div>
            </form>
        </div>
    </div>
</div>
</body>
</html>
