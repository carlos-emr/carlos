<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  DisplayDemographicConsultationRequests.jsp - Patient consultation request list

  Purpose:
  Renders ${page} (CarlosDemographicConsultationsViewModel) prepared by
  ConsultationWindowController and CarlosDemographicConsultationsViewModelAssembler.
  Client behavior lives in js/encounter/carlosDemographicConsultations.js.

  Security:
  - Enforced by ConsultationWindowController (_eChart, patient access, and _con read rights).

  A list that could not be loaded is reported above the table; it is never shown as an empty
  list (issue #5775).

  @since 2002-11-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources" scope="page"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesLang"/>
<fmt:message key="global.btnBack" var="btnBackLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.title"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/encounter/carlosDemographicConsultations.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosDemographicConsultations.js" defer="defer"/>
</head>

<body>
<div class="container-fluid demographic-consults-container"
     data-start="encounter.demographicConsultations"
     data-datatables-lang-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/DataTables/i18n/${carlos:forUriComponent(datatablesLang)}.json">

    <div class="page-header-bar d-flex align-items-center justify-content-between">
        <h4 class="page-header-title">
            <i class="fa-solid fa-stethoscope page-header-icon"></i>
            &nbsp;<fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgConsReqFor"/>
            <carlos:encode value="${page.patientLastName}"/>, <carlos:encode value="${page.patientFirstName}"/>
            <carlos:encode value="${page.patientSex}"/> <carlos:encode value="${page.patientAge}"/>
        </h4>
        <div>
            <a class="btn btn-primary btn-sm"
               href="${carlos:forHtmlAttribute(page.newConsultUrl)}"
               data-on-click="encounter.demographicConsultations.open">
                <i class="fa-solid fa-plus me-1"></i><fmt:message key="encounter.oscarConsultationRequest.ConsultChoice.btnNewCon"/>
            </a>
            <input type="button" class="btn btn-secondary btn-sm"
                   value="${carlos:forHtmlAttribute(btnBackLabel)}"
                   data-on-click="encounter.demographicConsultations.goBack"/>
        </div>
    </div>

    <p class="text-muted demographic-consults-hint">
        <fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgClickLink"/>
    </p>

    <c:if test="${not page.loaded}">
        <div class="alert alert-danger" role="alert" id="consultationListLoadFailed">
            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgListLoadFailed"/>
        </div>
    </c:if>

    <table id="consultTable" class="table table-sm table-striped table-hover demographic-consults-table">
        <thead>
            <tr>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgStatus"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formUrgency"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgPat"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgMRP"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgProvider"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgService"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgSpecialist"/></th>
                <th><fmt:message key="encounter.oscarConsultationRequest.DisplayDemographicConsultationRequests.msgRefDate"/></th>
            </tr>
        </thead>
        <tbody>
            <c:forEach items="${page.rows}" var="row">
                <tr>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}">
                        <c:if test="${not empty row.statusKey}">
                            <fmt:message key="${row.statusKey}"/>
                        </c:if>
                    </td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}">
                        <c:if test="${not empty row.urgencyKey}">
                            <fmt:message key="${row.urgencyKey}"/>
                        </c:if>
                    </td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}">
                        <a href="${carlos:forHtmlAttribute(row.viewRequestUrl)}"
                           data-on-click="encounter.demographicConsultations.open">
                            <carlos:encode value="${row.patientName}"/>
                        </a>
                    </td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.mrpName}"/></td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.consultProviderName}"/></td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}">
                        <a href="${carlos:forHtmlAttribute(row.viewRequestUrl)}"
                           data-on-click="encounter.demographicConsultations.open">
                            <carlos:encode value="${row.serviceDesc}"/>
                        </a>
                    </td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.specialistName}"/></td>
                    <td class="stat${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.referralDate}"/></td>
                </tr>
            </c:forEach>
        </tbody>
    </table>

</div>
</body>
</html>
