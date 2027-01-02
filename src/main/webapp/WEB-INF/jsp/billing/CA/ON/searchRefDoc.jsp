<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements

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
  Purpose: Supports searchRefDoc in the Ontario billing workflow.
  Expected request model data includes: refDocModel.
  Script: /js/billing/CA/ON/searchRefDoc.js.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="encounter.LeftNavBar.AllLabs" var="allLabel"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.fax" var="faxLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.optChooseSpec"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/searchRefDoc.js" defer="defer"/>
        <style>
            tr.ref-doc-row {
                cursor: pointer;
            }
            tr.ref-doc-row-even {
                background-color: #f9f9f9;
            }
            tr.ref-doc-row-odd {
                background-color: #ffffff;
            }
            tr.ref-doc-row:hover {
                background-color: LightBlue;
            }
            td.ref-doc-address {
                max-width: 200px;
                white-space: nowrap;
                overflow: hidden;
                text-overflow: ellipsis;
            }
        </style>
    </head>
    <body>
    <h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.optChooseSpec"/></h3>&nbsp;<carlos:encode value='${refDocModel.keyword}' context='html'/>&nbsp;<button
            type="button" class="btn btn-link" data-on-click="billing.searchRefDoc.showAll"><fmt:message key="report.reportindex.formAllProviders"/></button>
    <div class="container-fluid"
         data-start="billing.searchRefDoc"
         data-settings="${carlos:forJsonAttribute(refDocModel.settings)}"
         data-all-label="${carlos:forHtmlAttribute(allLabel)}"
         data-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json">
        <table style="width:100%" id="tblDocs" class="table table-sm">
            <thead>
            <tr class="title">
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.referralNo"/></th>
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.lastName"/></th>
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.firstName"/></th>
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.specialistType"/></th>
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.phone"/></th>
                <th scope="col"><fmt:message key="encounter.oscarConsultationRequest.config.AddSpecialist.address"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="sp" items="${refDocModel.specialists}" varStatus="ctr">
                <tr class="ref-doc-row ${ctr.index % 2 == 0 ? 'ref-doc-row-even' : 'ref-doc-row-odd'}"
                    tabindex="0"
                    data-on-click="billing.searchRefDoc.pick"
                    data-on-keydown="billing.searchRefDoc.pickKey"
                    data-referral-no="${carlos:forHtmlAttribute(sp.referralNo)}"
                    data-two-field-name="${carlos:forHtmlAttribute(sp.surname)},${carlos:forHtmlAttribute(sp.givenName)}"
                    data-to-name="Dr. ${carlos:forHtmlAttribute(sp.givenName)} ${carlos:forHtmlAttribute(sp.surname)}"
                    data-address="${carlos:forHtmlAttribute(sp.address)}"
                    data-phone="${carlos:forHtmlAttribute(sp.phone)}"
                    data-fax="${carlos:forHtmlAttribute(sp.fax)}">
                    <td><carlos:encode value='${sp.referralNo}' context='html'/></td>
                    <td><carlos:encode value='${sp.surname}' context='html'/></td>
                    <td><carlos:encode value='${sp.givenName}' context='html'/></td>
                    <td><carlos:encode value='${sp.specialty}' context='html'/></td>
                    <td title="${carlos:forHtmlAttribute(faxLabel)} ${carlos:forHtmlAttribute(sp.fax)}"><carlos:encode value='${sp.phone}' context='html'/></td>
                    <td class="ref-doc-address"
                        title="${carlos:forHtmlAttribute(sp.address)}"><carlos:encode value='${sp.address}' context='html'/></td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        <br>
        <a class="btn btn-secondary"
           href="${pageContext.request.contextPath}/encounter/oscarConsultationRequest/config/ViewEditSpecialists"><fmt:message key="encounter.oscarConsultationRequest.config.EditSpecialists.title"/></a>
    </div>
    </body>
</html>
