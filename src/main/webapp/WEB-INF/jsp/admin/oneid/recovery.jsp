<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, see <https://www.gnu.org/licenses/>.

    SPDX-License-Identifier: AGPL-3.0-or-later

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    Ontario ONE ID Emergency Recovery & Bulk Reconciliation Page
    @since 2026-12-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="oneid.admin.recovery.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body class="bg-light">
<main class="container py-4">
    <h1 class="h4 mb-3"><fmt:message key="oneid.admin.recovery.heading"/></h1>

    <c:if test="${oneIdRecoverySuccess eq true}">
        <div class="alert alert-success" role="status">
            <fmt:message key="oneid.admin.recovery.completedSuccess"/>
            <c:if test="${not empty oneIdSupportRef}">
                (<code><carlos:encode value="${oneIdSupportRef}" context="html"/></code>)
            </c:if>
        </div>
    </c:if>
    <c:if test="${not empty oneIdRecoveryError}">
        <div class="alert alert-danger" role="alert">
            <carlos:encode value="${oneIdRecoveryError}" context="html"/>
        </div>
    </c:if>

    <div class="card mb-3">
        <div class="card-header"><fmt:message key="oneid.admin.recovery.emergencyUnlinkHeading"/></div>
        <div class="card-body">
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery">
                <input type="hidden" name="operation" value="emergencyUnlink"/>
                <div class="row g-3">
                    <div class="col-md-4">
                        <label class="form-label" for="targetSecurityNo"><fmt:message key="oneid.admin.recovery.securityNoLabel"/></label>
                        <input id="targetSecurityNo" name="targetSecurityNo" type="number" min="1" class="form-control" required/>
                    </div>
                    <div class="col-md-8">
                        <label class="form-label" for="unlinkReason"><fmt:message key="oneid.admin.recovery.reasonLabel"/></label>
                        <select id="unlinkReason" name="reason" class="form-select" required>
                            <option value="CREDENTIAL_LOST"><fmt:message key="oneid.admin.recovery.reason.credentialLost"/></option>
                            <option value="ACCOUNT_COMPROMISE"><fmt:message key="oneid.admin.recovery.reason.accountCompromise"/></option>
                            <option value="STAFF_DEPARTURE"><fmt:message key="oneid.admin.recovery.reason.staffDeparture"/></option>
                            <option value="ADMIN_RECOVERY"><fmt:message key="oneid.admin.recovery.reason.adminRecovery"/></option>
                        </select>
                    </div>
                </div>
                <button type="submit" class="btn btn-danger btn-sm mt-3"><fmt:message key="oneid.admin.recovery.emergencyUnlinkButton"/></button>
            </form>
        </div>
    </div>

    <div class="card">
        <div class="card-header text-danger"><fmt:message key="oneid.admin.recovery.bulkReconcileHeading"/></div>
        <div class="card-body">
            <p class="small text-muted"><fmt:message key="oneid.admin.recovery.bulkReconcileNotice"/></p>
            <form method="post" action="${pageContext.request.contextPath}/admin/oneId/recovery">
                <input type="hidden" name="operation" value="disableAndReconcile"/>
                <div class="mb-3">
                    <label class="form-label" for="reconcileReason"><fmt:message key="oneid.admin.recovery.reasonLabel"/></label>
                    <select id="reconcileReason" name="reason" class="form-select" required>
                        <option value="POST_CDS_RECONCILE"><fmt:message key="oneid.admin.recovery.reason.postCdsReconcile"/></option>
                        <option value="ACCOUNT_COMPROMISE"><fmt:message key="oneid.admin.recovery.reason.accountCompromise"/></option>
                        <option value="ADMIN_RECOVERY"><fmt:message key="oneid.admin.recovery.reason.adminRecovery"/></option>
                    </select>
                </div>
                <button type="submit" class="btn btn-warning btn-sm"><fmt:message key="oneid.admin.recovery.bulkReconcileButton"/></button>
            </form>
        </div>
    </div>
</main>
</body>
</html>
