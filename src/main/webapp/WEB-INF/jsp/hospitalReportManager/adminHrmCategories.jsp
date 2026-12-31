<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; version 3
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

    Purpose:
        OntarioMD HRM v4.3 category and facility/report-type subclass mapping administration.

    Parameters:
        Reads the request attributes "hrmAdminCategories" (HrmAdminCategoriesViewModel) and "formSubmissionToken".

    Security:
        Zero scriptlets. Every dynamic value is encoded with <carlos:encode> or
        ${carlos:forHtmlAttribute(...)}. All mutations use HTTP POST with CSRFGuard tokens.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="model" value="${requestScope.hrmAdminCategories}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.admin.categories.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
</head>
<body class="bg-light">
<main class="container py-3" style="max-width: 1140px;">
    <div class="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
        <h1 class="h4 mb-0">
            <i class="fa-solid fa-tags me-2" aria-hidden="true"></i><fmt:message key="hrm.admin.categories.heading"/>
        </h1>
        <a href="${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmConfig" class="btn btn-sm btn-outline-secondary">
            <fmt:message key="hrm.admin.nav.config"/>
        </a>
    </div>

    <c:if test="${not empty model.outcome()}">
        <c:choose>
            <c:when test="${model.outcome() eq 'CATEGORY_SAVED'}">
                <div id="hrmCatOutcome" class="alert alert-success" role="status">
                    <fmt:message key="hrm.admin.categories.outcome.categorySaved"/>
                </div>
            </c:when>
            <c:when test="${model.outcome() eq 'MAPPING_SAVED'}">
                <div id="hrmCatOutcome" class="alert alert-success" role="status">
                    <fmt:message key="hrm.admin.categories.outcome.mappingSaved"/>
                </div>
            </c:when>
            <c:when test="${model.outcome() eq 'MAPPING_DELETED'}">
                <div id="hrmCatOutcome" class="alert alert-success" role="status">
                    <fmt:message key="hrm.admin.categories.outcome.mappingDeleted"/>
                </div>
            </c:when>
            <c:when test="${model.outcome() eq 'MAPPING_NOT_FOUND'}">
                <div id="hrmCatOutcome" class="alert alert-warning" role="alert">
                    <fmt:message key="hrm.admin.categories.outcome.mappingNotFound"/>
                </div>
            </c:when>
        </c:choose>
    </c:if>

    <c:if test="${not empty model.errors()}">
        <div id="hrmCatErrors" class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="err" items="${model.errors()}">
                    <li><carlos:encode value="${err}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <section class="card mb-3" aria-labelledby="hrmCategoriesHeading">
        <div class="card-header">
            <h2 id="hrmCategoriesHeading" class="h6 mb-0"><fmt:message key="hrm.admin.categories.listHeading"/></h2>
        </div>
        <div class="card-body">
            <c:if test="${model.canWrite()}">
                <form id="hrmAddCategoryForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/SaveHrmCategory" class="row g-2 mb-3">
                    <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='${formSubmissionToken}' context='htmlAttribute'/>"/>
                    <div class="col-md-4">
                        <label class="form-label small" for="cat-name"><fmt:message key="hrm.admin.categories.label.name"/></label>
                        <input id="cat-name" name="categoryName" type="text" required="required" maxlength="255" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label small" for="cat-mnemonic"><fmt:message key="hrm.admin.categories.label.mnemonic"/></label>
                        <input id="cat-mnemonic" name="subClassNameMnemonic" type="text" maxlength="255" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label small" for="cat-facility"><fmt:message key="hrm.admin.categories.label.facility"/></label>
                        <input id="cat-facility" name="sendingFacilityId" type="text" maxlength="50" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-2 d-flex align-items-end">
                        <button type="submit" class="btn btn-sm btn-primary w-100">
                            <fmt:message key="hrm.admin.categories.saveCategory"/>
                        </button>
                    </div>
                </form>
            </c:if>

            <div class="table-responsive">
                <table class="table table-sm table-striped mb-0">
                    <thead>
                        <tr>
                            <th>ID</th>
                            <th><fmt:message key="hrm.admin.categories.label.name"/></th>
                            <th><fmt:message key="hrm.admin.categories.label.mnemonic"/></th>
                            <th><fmt:message key="hrm.admin.categories.label.facility"/></th>
                        </tr>
                    </thead>
                    <tbody>
                        <c:forEach var="cat" items="${model.categories()}">
                            <tr>
                                <td><carlos:encode value="${cat.id()}"/></td>
                                <td><carlos:encode value="${cat.categoryName()}"/></td>
                                <td><carlos:encode value="${cat.subClassNameMnemonic()}"/></td>
                                <td><carlos:encode value="${cat.sendingFacilityId()}"/></td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
        </div>
    </section>

    <section class="card mb-3" aria-labelledby="hrmMappingsHeading">
        <div class="card-header">
            <h2 id="hrmMappingsHeading" class="h6 mb-0"><fmt:message key="hrm.admin.categories.mappingsHeading"/></h2>
        </div>
        <div class="card-body">
            <c:if test="${model.canWrite()}">
                <form id="hrmAddMappingForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/SaveHrmSubClassMapping" class="row g-2 mb-3">
                    <div class="col-md-3">
                        <label class="form-label small" for="map-class"><fmt:message key="hrm.admin.categories.label.reportClass"/></label>
                        <select id="map-class" name="className" class="form-select form-select-sm" required="required">
                            <c:forEach var="cls" items="${model.standardClasses()}">
                                <option value="${carlos:forHtmlAttribute(cls)}"><carlos:encode value="${cls}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small" for="map-facility"><fmt:message key="hrm.admin.categories.label.facility"/></label>
                        <input id="map-facility" name="sendingFacilityId" type="text" value="*" maxlength="50" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small" for="map-subclass"><fmt:message key="hrm.admin.categories.label.subClassName"/></label>
                        <input id="map-subclass" name="subClassName" type="text" required="required" maxlength="255" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-2">
                        <label class="form-label small" for="map-mnemonic"><fmt:message key="hrm.admin.categories.label.mnemonic"/></label>
                        <input id="map-mnemonic" name="subClassMnemonic" type="text" maxlength="255" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label small" for="map-category"><fmt:message key="hrm.displayHRMDocList.category"/></label>
                        <select id="map-category" name="hrmCategoryId" class="form-select form-select-sm" required="required">
                            <c:forEach var="cat" items="${model.categories()}">
                                <option value="${carlos:forHtmlAttribute(cat.id())}"><carlos:encode value="${cat.categoryName()}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-md-9">
                        <label class="form-label small" for="map-desc"><fmt:message key="hrm.displayHRMDocList.description"/></label>
                        <input id="map-desc" name="subClassDescription" type="text" maxlength="255" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-3 d-flex align-items-end">
                        <button type="submit" class="btn btn-sm btn-primary w-100">
                            <fmt:message key="hrm.admin.categories.saveMapping"/>
                        </button>
                    </div>
                </form>
            </c:if>

            <div class="table-responsive">
                <table class="table table-sm table-striped mb-0">
                    <thead>
                        <tr>
                            <th><fmt:message key="hrm.admin.categories.label.facility"/></th>
                            <th><fmt:message key="hrm.admin.categories.label.reportClass"/></th>
                            <th><fmt:message key="hrm.admin.categories.label.subClassName"/></th>
                            <th><fmt:message key="hrm.admin.categories.label.mnemonic"/></th>
                            <th><fmt:message key="hrm.displayHRMDocList.description"/></th>
                            <th><fmt:message key="hrm.displayHRMDocList.category"/></th>
                            <th><fmt:message key="hrm.admin.config.alert.action"/></th>
                        </tr>
                    </thead>
                    <tbody>
                        <c:forEach var="rule" items="${model.subClassRules()}">
                            <tr>
                                <td><carlos:encode value="${rule.sendingFacilityId()}"/></td>
                                <td><carlos:encode value="${rule.className()}"/></td>
                                <td><carlos:encode value="${rule.subClassName()}"/></td>
                                <td><carlos:encode value="${rule.subClassMnemonic()}"/></td>
                                <td><carlos:encode value="${rule.subClassDescription()}"/></td>
                                <td><carlos:encode value="${rule.categoryName()}"/></td>
                                <td>
                                    <c:if test="${model.canWrite()}">
                                        <form method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/DeleteHrmSubClassMapping" class="d-inline">
                                            <input type="hidden" name="mappingId" value="${carlos:forHtmlAttribute(rule.id())}"/>
                                            <button type="submit" class="btn btn-sm btn-outline-danger">
                                                <fmt:message key="hrm.admin.categories.deleteMapping"/>
                                            </button>
                                        </form>
                                    </c:if>
                                </td>
                            </tr>
                        </c:forEach>
                    </tbody>
                </table>
            </div>
        </div>
    </section>
</main>
</body>
</html>
