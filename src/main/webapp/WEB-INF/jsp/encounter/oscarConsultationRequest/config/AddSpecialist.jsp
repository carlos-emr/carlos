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
<fmt:message var="operation" key="${empty page.specId ? 'encounter.oscarConsultationRequest.config.AddSpecialist.addOperation' : 'encounter.oscarConsultationRequest.config.AddSpecialist.updateOperation'}"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/encounter/carlosConsultationConfig.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosAddSpecialist.js" defer="defer"/>
        <title><carlos:encode value="${operation}"/></title>
    </head>

    <body>
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <div class="container-fluid" data-start="encounter.addSpecialist"
         data-settings="${carlos:forJsonAttribute(page.scriptSettings)}">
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
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgSpecialistAdded" var="msgSpecialistAdded">
                            <fmt:param value="${page.added}"/>
                        </fmt:message>
                        <carlos:encode value="${msgSpecialistAdded}"/>
                    </div>
                </c:if>

                <form action="${pageContext.request.contextPath}${empty page.specId ? '/encounter/AddSpecialist' : '/encounter/UpdateSpecialist'}" method="post">
                    <c:if test="${empty page.specId and not empty page.submissionToken}">
                        <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionTokenParameter)}"
                               value="${carlos:forHtmlAttribute(page.submissionToken)}"/>
                    </c:if>
                    <c:if test="${not empty page.specId}">
                        <input type="hidden" name="specId" id="specId" value="${carlos:forHtmlAttribute(page.specId)}"/>
                    </c:if>

                    <c:if test="${page.cpsoSearchEnabled}">
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.lastNamePlaceholder" var="cpsoAttrLNPlaceholder"/>
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.firstNamePlaceholder" var="cpsoAttrFNPlaceholder"/>
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.ariaSearching" var="cpsoAttrAriaSearching"/>
                        <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.ariaResults" var="cpsoAttrAriaResults"/>
                        <div class="card mb-3 carlos-cpso-card">
                            <div class="card-header text-white py-2 carlos-cpso-header">
                                <strong><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.title"/></strong>
                                <small class="ms-2"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.subtitle"/></small>
                            </div>
                            <div class="card-body py-2">
                                <div class="row mb-2">
                                    <div class="col-md-5">
                                        <label for="cpsoLastName" class="form-label form-label-sm mb-1"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.lastNameLabel"/></label>
                                        <input type="text" id="cpsoLastName" class="form-control form-control-sm" placeholder="${carlos:forHtmlAttribute(cpsoAttrLNPlaceholder)}" autocomplete="off"/>
                                    </div>
                                    <div class="col-md-5">
                                        <label for="cpsoFirstName" class="form-label form-label-sm mb-1"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.firstNameLabel"/></label>
                                        <input type="text" id="cpsoFirstName" class="form-control form-control-sm" placeholder="${carlos:forHtmlAttribute(cpsoAttrFNPlaceholder)}" autocomplete="off"/>
                                    </div>
                                    <div class="col-md-2 d-flex align-items-end">
                                        <span id="cpsoSpinner" class="spinner-border spinner-border-sm text-primary carlos-cpso-spinner" role="status" aria-label="${carlos:forHtmlAttribute(cpsoAttrAriaSearching)}"></span>
                                    </div>
                                </div>
                                <div id="cpsoResults" class="carlos-cpso-results" role="listbox" aria-live="polite" aria-label="${carlos:forHtmlAttribute(cpsoAttrAriaResults)}">
                                </div>
                                <small class="form-text text-muted"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cpsoSearch.hint"/></small>
                            </div>
                        </div>
                    </c:if>

                    <div class="row mb-2">
                        <div class="col-md-4">
                            <label for="firstName" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.firstName"/></label>
                            <input type="text" name="firstName" id="firstName" maxlength="32" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.firstName)}"/>
                        </div>
                        <div class="col-md-4">
                            <label for="lastName" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.lastName"/></label>
                            <input type="text" name="lastName" id="lastName" maxlength="32" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.lastName)}"/>
                        </div>
                        <div class="col-md-4">
                            <label for="proLetters" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.professionalLetters"/></label>
                            <input type="text" name="proLetters" id="proLetters" maxlength="20" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.proLetters)}"/>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="address" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.address"/></label>
                            <textarea name="address" id="address" maxlength="255" class="form-control" cols="30" rows="3"><carlos:encode value="${page.specialist.address}"/></textarea>
                            <small class="form-text text-muted"><carlos:encode value="${page.consultationComments}"/></small>
                        </div>
                        <div class="col-md-6">
                            <label for="annotation" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.Annotation"/></label>
                            <textarea name="annotation" id="annotation" class="form-control" cols="30" rows="3"><carlos:encode value="${page.specialist.annotation}"/></textarea>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="phone" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.phone"/></label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="phone" id="phone" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.phone)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="fax" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.fax"/></label>
                            <input data-carlos-phone="fax" data-carlos-phone-notes="annotation" type="text" name="fax" id="fax" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.fax)}"/>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="privatePhoneNumber" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.privatePhoneNumber"/></label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="privatePhoneNumber" id="privatePhoneNumber" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.privatePhoneNumber)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="cellPhoneNumber" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.cellPhoneNumber"/></label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="cellPhoneNumber" id="cellPhoneNumber" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.cellPhoneNumber)}"/>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="pagerNumber" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.pagerNumber"/></label>
                            <input data-carlos-phone="phone" data-carlos-phone-notes="annotation" type="text" name="pagerNumber" id="pagerNumber" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.pagerNumber)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="salutation" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.salutation"/></label>
                            <select name="salutation" id="salutation" class="form-select">
                                <option value=""><fmt:message key="demographic.demographiceditdemographic.msgNotSet"/></option>
                                <option value="Dr." ${page.specialist.salutation == 'Dr.' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgDr"/></option>
                                <option value="Mr." ${page.specialist.salutation == 'Mr.' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgMr"/></option>
                                <option value="Mrs." ${page.specialist.salutation == 'Mrs.' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgMrs"/></option>
                                <option value="Miss" ${page.specialist.salutation == 'Miss' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgMiss"/></option>
                                <option value="Ms." ${page.specialist.salutation == 'Ms.' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.msgMs"/></option>
                            </select>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="website" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.website"/></label>
                            <input type="text" name="website" id="website" maxlength="128" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.website)}"/>
                        </div>
                        <div class="col-md-6">
                            <label for="email" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.email"/></label>
                            <input type="text" name="email" id="email" maxlength="128" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.email)}"/>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="specType" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.specialistType"/></label>
                            <select id="specType" name="specType" class="form-select">
                                <option value="0" ${page.anySpecialtySelected ? '' : 'selected'}>&nbsp;</option>
                                <c:forEach items="${page.specialties}" var="specialtyType">
                                    <option value="${carlos:forHtmlAttribute(specialtyType.id)}" ${specialtyType.selected ? 'selected' : ''}>
                                        <carlos:encode value="${specialtyType.desc}"/>
                                    </option>
                                </c:forEach>
                            </select>
                        </div>
                        <div class="col-md-6">
                            <label for="referralNo" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.referralNo"/></label>
                            <c:if test="${page.referralNoInUse}">
                                <div class="text-danger mb-1"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.referralNoInUse"/></div>
                            </c:if>
                            <c:if test="${page.referralNoInvalid}">
                                <div class="text-danger mb-1">
                                    <fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.referralNoInvalid" var="msgReferralNoInvalid">
                                        <fmt:param value="${page.referralNoMsg}"/>
                                    </fmt:message>
                                    <carlos:encode value="${msgReferralNoInvalid}"/>
                                </div>
                            </c:if>
                            <input type="text" name="referralNo" id="referralNo" maxlength="6" class="form-control" value="${carlos:forHtmlAttribute(page.specialist.referralNo)}"/>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-6">
                            <label for="institution" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.institution"/></label>
                            <select name="institution" id="institution" class="form-select">
                                <option value="0">Select Below</option>
                                <c:forEach items="${page.institutions}" var="institution">
                                    <option value="${carlos:forHtmlAttribute(institution.id)}"><carlos:encode value="${institution.name}"/></option>
                                </c:forEach>
                            </select>
                        </div>
                        <div class="col-md-6">
                            <label for="department" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.department"/></label>
                            <select name="department" id="department" class="form-select">
                                <option value="0">Select Below</option>
                            </select>
                        </div>
                    </div>

                    <div class="row mb-2">
                        <div class="col-md-3">
                            <label for="hideFromView" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.hideFromView"/></label>
                            <select name="hideFromView" id="hideFromView" class="form-select">
                                <option value="false">false</option>
                                <option value="true" ${page.specialist.hideFromView ? 'selected' : ''}>true</option>
                            </select>
                        </div>
                    </div>
                    <div class="row mb-3">
                        <div class="col-md-6">
                            <label for="eformId" class="form-label"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.eform"/></label>
                            <select name="eformId" id="eformId" class="form-select">
                                <option value="0">--None--</option>
                                <c:forEach var="eform" items="${page.eforms}">
                                    <option value="${carlos:forHtmlAttribute(eform.id)}" ${eform.selected ? 'selected' : ''}>
                                        <carlos:encode value="${eform.formName}"/>
                                    </option>
                                </c:forEach>
                            </select>
                        </div>
                    </div>

                    <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(operation)}"/>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>
