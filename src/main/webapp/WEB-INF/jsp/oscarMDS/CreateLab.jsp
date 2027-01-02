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
<%--
    CreateLab.jsp — "Create Lab" inbox sub-page popup.

    Renders the manual HL7 lab entry form that posts to
    /oscarMDS/SaveManualLab (LabEntryController). Access is enforced by
    @RequiresPrivilege(value = "_lab", level = WRITE) on LabEntryController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<fmt:message key="oscarMDS.createLab.confirmSave" var="confirmSaveMsg"/>
<c:if test="${requestScope.submittedLabRows ne null}">
    <c:set var="submittedLab" value="${param}" scope="request"/>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="global.createLab"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/createLab.js" defer="defer"/>
</head>
<body>
<div class="container"
     data-start="mds.createLab"
     data-search-demo-url="${pageContext.request.contextPath}/demographic/SearchDemographic"
     data-search-provider-url="${pageContext.request.contextPath}/provider/SearchProviderForLab"
     data-create-lab-test-url="${pageContext.request.contextPath}/oscarMDS/ViewCreateLabTest"
     data-confirm-save="${carlos:forHtmlAttribute(confirmSaveMsg)}">
    <div class="page-header-bar">
        <h4 class="page-header-title"><fmt:message key="global.createLab"/></h4>
        <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">
            <fmt:message key="oscarMDS.createLab.back"/>
        </button>
    </div>

    <carlos:messages value="${requestScope.actionErrors}" cssClass="errorMessage"/>
    <carlos:messages value="${requestScope.actionMessages}" cssClass="actionMessage"/>

    <form name="testForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/SaveManualLab"
          class="needs-validation" novalidate data-on-submit="mds.createLab.confirmSave">
        <input type="hidden" name="test_num" id="test_num" value="${carlos:forHtmlAttribute(submittedLabRows != null ? submittedLabRows.size() : 0)}"/>
        <input type="hidden" id="next_test_id" value="${carlos:forHtmlAttribute(lastSubmittedLabRow != null ? lastSubmittedLabRow : 0)}"/>

        <div class="card mb-3">
            <div class="card-header fw-bold"><fmt:message key="oscarMDS.createLab.laboratoryInformation"/></div>
            <div class="card-body">
                <div class="row g-3">
                    <div class="col-md-4">
                        <label class="form-label" for="labname"><fmt:message key="oscarMDS.createLab.labName"/></label>
                        <select class="form-select form-select-sm" name="labname" id="labname">
                            <option value="CML"${empty submittedLab.labname || submittedLab.labname eq 'CML' ? ' selected' : ''}>CML</option>
                            <option value="MDS"${submittedLab.labname eq 'MDS' ? ' selected' : ''}>MDS</option>
                            <option value="GDML"${submittedLab.labname eq 'GDML' ? ' selected' : ''}>GDML</option>
                            <option value="PATHL7"${submittedLab.labname eq 'PATHL7' ? ' selected' : ''}>EXCELLERIS</option>
                            <option value="ALPHA"${submittedLab.labname eq 'ALPHA' ? ' selected' : ''}>ALPHA</option>
                            <option value="IHAPOI"${submittedLab.labname eq 'IHAPOI' ? ' selected' : ''}>IHAPOI</option>
                            <option value="CLS"${submittedLab.labname eq 'CLS' ? ' selected' : ''}>CLS</option>
                            <option value="OTHER"${submittedLab.labname eq 'OTHER' ? ' selected' : ''}>Other</option>
                        </select>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="accession"><fmt:message key="oscarMDS.createLab.accession"/></label>
                        <input type="text" class="form-control form-control-sm" name="accession" id="accession" value="${carlos:forHtmlAttribute(submittedLab.accession)}"/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="lab_req_date"><fmt:message key="oscarMDS.createLab.labReqDate"/> <span class="text-danger">*</span></label>
                        <div class="input-group input-group-sm">
                            <input type="text" class="form-control form-control-sm" name="lab_req_date" id="lab_req_date" value="${carlos:forHtmlAttribute(submittedLab.lab_req_date)}" required>
                            <button type="button" class="input-group-text" id="lab_req_date_cal" aria-label="<fmt:message key='oscarMDS.createLab.labReqDate'/>">
                                <img src="${pageContext.request.contextPath}/images/cal.gif" alt="">
                            </button>
                        </div>
                        <div class="invalid-feedback"><fmt:message key="oscarMDS.createLab.validation.labReqDate"/></div>
                    </div>
                </div>
            </div>
        </div>

        <div class="card mb-3">
            <div class="card-header fw-bold"><fmt:message key="oscarMDS.createLab.orderingProvider"/></div>
            <div class="card-body">
                <div class="row g-3">
                    <div class="col-md-3">
                        <label class="form-label" for="billingNo"><fmt:message key="oscarMDS.createLab.billingNum"/></label>
                        <input type="text" class="form-control form-control-sm" name="billingNo" id="billingNo" value="${carlos:forHtmlAttribute(submittedLab.billingNo)}"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label" for="pLastname"><fmt:message key="oscarMDS.createLab.lastname"/></label>
                        <input type="text" class="form-control form-control-sm" name="pLastname" id="pLastname" value="${carlos:forHtmlAttribute(submittedLab.pLastname)}"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label" for="pFirstname"><fmt:message key="oscarMDS.createLab.firstname"/></label>
                        <input type="text" class="form-control form-control-sm" name="pFirstname" id="pFirstname" value="${carlos:forHtmlAttribute(submittedLab.pFirstname)}"/>
                    </div>
                    <div class="col-md-3">
                        <label class="form-label" for="cc"><fmt:message key="oscarMDS.createLab.cc"/></label>
                        <input type="text" class="form-control form-control-sm" name="cc" id="cc" value="${carlos:forHtmlAttribute(submittedLab.cc)}"/>
                    </div>
                </div>
            </div>
        </div>

        <div class="card mb-3">
            <div class="card-header fw-bold"><fmt:message key="oscarMDS.createLab.patientInformation"/></div>
            <div class="card-body">
                <div class="row g-3">
                    <div class="col-md-4">
                        <label class="form-label" for="lastname"><fmt:message key="oscarMDS.createLab.lastname"/> <span class="text-danger">*</span></label>
                        <input type="text" class="form-control form-control-sm" name="lastname" id="lastname" value="${carlos:forHtmlAttribute(submittedLab.lastname)}" required/>
                        <div class="invalid-feedback"><fmt:message key="oscarMDS.createLab.validation.lastname"/></div>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="firstname"><fmt:message key="oscarMDS.createLab.firstname"/></label>
                        <input type="text" class="form-control form-control-sm" name="firstname" id="firstname" value="${carlos:forHtmlAttribute(submittedLab.firstname)}"/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="sex"><fmt:message key="oscarMDS.createLab.sex"/></label>
                        <select class="form-select form-select-sm" name="sex" id="sex">
                            <option value="M"${empty submittedLab.sex || submittedLab.sex eq 'M' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.male"/></option>
                            <option value="F"${submittedLab.sex eq 'F' ? ' selected' : ''}><fmt:message key="oscarMDS.createLab.female"/></option>
                        </select>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="dob"><fmt:message key="oscarMDS.createLab.dob"/> <span class="text-danger">*</span></label>
                        <div class="input-group input-group-sm">
                            <input type="text" class="form-control form-control-sm" name="dob" id="dob" value="${carlos:forHtmlAttribute(submittedLab.dob)}" required>
                            <button type="button" class="input-group-text" id="dob_cal" aria-label="<fmt:message key='oscarMDS.createLab.dob'/>">
                                <img src="${pageContext.request.contextPath}/images/cal.gif" alt="">
                            </button>
                        </div>
                        <div class="invalid-feedback"><fmt:message key="oscarMDS.createLab.validation.dob"/></div>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="hin"><fmt:message key="oscarMDS.createLab.hin"/></label>
                        <input type="text" class="form-control form-control-sm" name="hin" id="hin" value="${carlos:forHtmlAttribute(submittedLab.hin)}"/>
                    </div>
                    <div class="col-md-4">
                        <label class="form-label" for="phone"><fmt:message key="oscarMDS.createLab.phone"/></label>
                        <input type="text" class="form-control form-control-sm" name="phone" id="phone" value="${carlos:forHtmlAttribute(submittedLab.phone)}"/>
                    </div>
                </div>
            </div>
        </div>

        <div class="card mb-3">
            <div class="card-header fw-bold"><fmt:message key="oscarMDS.createLab.tests"/></div>
            <div class="card-body">
                <div id="test_container">
                    <c:forEach var="rowId" items="${submittedLabRows}">
                        <c:set var="restoredLabRowId" value="${rowId}" scope="request"/>
                        <jsp:include page="CreateLabTest.jsp"/>
                    </c:forEach>
                </div>
                <p id="emptyTestsNotice" class="text-muted small mb-2"${not empty submittedLabRows ? ' hidden' : ''}>
                    <fmt:message key="oscarMDS.createLab.validation.requireTest"/>
                </p>
                <div id="testLoadError" class="alert alert-danger py-1 small mb-2" role="alert" hidden>
                    <fmt:message key="oscarMDS.createLab.validation.loadTest"/>
                </div>
                <button type="button" class="btn btn-success btn-sm mt-2" data-on-click="mds.createLab.addTest">
                    <fmt:message key="oscarMDS.createLab.addTest"/>
                </button>
            </div>
        </div>

        <div class="d-flex justify-content-end mb-3">
            <input type="submit" class="btn btn-primary btn-sm" value="<fmt:message key='oscarMDS.createLab.submitEMR'/>"
                   ${empty submittedLabRows ? 'disabled' : ''}>
        </div>
    </form>
</div>
</body>
</html>
