<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message var="operation" key="${empty page.id ? 'encounter.oscarConsultationRequest.config.AddInstitution.addOperation' : 'encounter.oscarConsultationRequest.config.AddInstitution.updateOperation'}"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <title><carlos:encode value="${operation}"/></title>
    </head>

    <body>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title"><carlos:encode value="${operation}"/></h5>
        </div>

        <c:if test="${not empty actionErrors}">
            <div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            </div>
        </c:if>

        <div class="row">
            <div class="col-md-3 consult-sidebar">
                <nav class="nav nav-pills flex-column">
                    <c:forEach items="${page.navItems}" var="item">
                        <a href="${carlos:forHtmlAttribute(item.href)}" class="nav-link${item.active ? ' active' : ''}"<c:if test="${item.active}"> aria-current="page"</c:if>><fmt:message key="${item.labelKey}"/></a>
                    </c:forEach>
                </nav>
            </div>

            <div class="col-md-9">
                <c:if test="${not empty page.added}">
                    <div class="alert alert-success">
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddInstitution.msgInstitutionAdded" var="msgInstitutionAdded">
                            <fmt:param value="${page.added}"/>
                        </fmt:message>
                        <carlos:encode value="${msgInstitutionAdded}"/>
                    </div>
                </c:if>

                <form action="${pageContext.request.contextPath}${empty page.id ? '/encounter/AddInstitution' : '/encounter/UpdateInstitution'}" method="post">
                    <c:if test="${empty page.id and not empty page.submissionToken}">
                        <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionTokenParameter)}"
                               value="${carlos:forHtmlAttribute(page.submissionToken)}"/>
                    </c:if>
                    <c:if test="${not empty page.id}">
                        <input type="hidden" name="id" id="id" value="${carlos:forHtmlAttribute(page.id)}"/>
                    </c:if>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="inst-name" class="form-label">Name</label>
                            <input type="text" name="name" id="inst-name" maxlength="255" class="form-control" value="${carlos:forHtmlAttribute(page.institution.name)}"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="address" class="form-label">Address</label>
                            <input type="text" name="address" id="address" maxlength="255" class="form-control" value="${carlos:forHtmlAttribute(page.institution.address)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="city" class="form-label">City</label>
                            <input type="text" name="city" id="city" maxlength="100" class="form-control" value="${carlos:forHtmlAttribute(page.institution.city)}"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="province" class="form-label">Province</label>
                            <input type="text" name="province" id="province" maxlength="100" class="form-control" value="${carlos:forHtmlAttribute(page.institution.province)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="postal" class="form-label">Postal Code</label>
                            <input type="text" name="postal" id="postal" maxlength="10" class="form-control" value="${carlos:forHtmlAttribute(page.institution.postal)}"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="phone" class="form-label">Phone</label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="phone" id="phone" class="form-control" value="${carlos:forHtmlAttribute(page.institution.phone)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="fax" class="form-label">Fax</label>
                            <input data-carlos-phone="fax" data-carlos-phone-notes="annotation" type="text" name="fax" id="fax" class="form-control" value="${carlos:forHtmlAttribute(page.institution.fax)}"/>
                        </div>
                    </div>
                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="website" class="form-label">Website</label>
                            <input type="text" name="website" id="website" maxlength="100" class="form-control" value="${carlos:forHtmlAttribute(page.institution.website)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="email" class="form-label">Email</label>
                            <input type="text" name="email" id="email" maxlength="50" class="form-control" value="${carlos:forHtmlAttribute(page.institution.email)}"/>
                        </div>
                    </div>
                    <div class="row mb-3">
                        <div class="col-md-6">
                            <label for="annotation" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.Annotation"/></label>
                            <textarea name="annotation" id="annotation" class="form-control" rows="3"><carlos:encode value="${page.institution.annotation}"/></textarea>
                        </div>
                    </div>
                    <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(operation)}"/>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>
