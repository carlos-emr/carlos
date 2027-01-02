<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Lists clinic pharmacies and the preferences for the authorised patient using the page view
    model prepared by RxPharmacyController.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${not page.sessionValid}">
    <c:redirect url="error.html"/>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE HTML>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="SelectPharmacy.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/carlosrx/forms.css"/>
        <carlos:stylesheet href="/css/rx/selectPharmacy.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/carlosrx/js/rx-patient-context.js"
                       data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                       data-chart-context="${carlos:forHtmlAttribute(page.chartContext)}"
                       defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/selectPharmacy.js" defer="defer"/>
    </head>
    <body data-start="rx.selectPharmacy"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="container-fluid p-0">

        <form id="pharmacyForm">
            <input type="hidden" id="demographicNo" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
            <table id="AutoNumber1">
                <tr>
                    <th class="DivContentTitle">
                        <h2><fmt:message key="SelectPharmacy.title"/>
                            <span class="rx-select-pharmacy-subtitle">
                                <fmt:message key="SearchDrug.nameText"/>
                                <carlos:encode value="${page.surname}"/>, <carlos:encode value="${page.firstName}"/>
                            </span>
                            <input type="button" class="btn btn-light"
                                   data-on-click="rx.selectPharmacy.return"
                                   value="Return to CARLOS Rx"/>
                        </h2>
                    </th>
                </tr>

                <tr>
                    <td>
                        <table class="table table-sm">
                            <tr>
                                <th class="DivContentSectionHeadTitle">
                                    <h4>Preferred pharmacies</h4>
                                    <span class="rx-select-pharmacy-normal">First choice at the top</span>
                                </th>
                                <th class="DivContentSelectionTitle">
                                    <h4>Clinic pharmacies
                                        <button type="button" class="btn btn-link btn-sm"
                                                data-on-click="rx.selectPharmacy.add">Add pharmacy</button>
                                    </h4>
                                    <div class="d-flex flex-wrap align-items-center gap-2">
                                        <div class="mb-3"><label for="pharmacySearch">Pharmacy Name </label>
                                            <input type="text" class="form-control" id="pharmacySearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                        <div class="mb-3"><label for="pharmacyAddressSearch">Address </label>
                                            <input type="text" class="form-control" id="pharmacyAddressSearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                        <div class="mb-3"><label for="pharmacyCitySearch">City </label>
                                            <input type="text" class="form-control" id="pharmacyCitySearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                        <div class="mb-3"><label for="pharmacyPostalCodeSearch">Postal Code </label>
                                            <input type="text" class="form-control" id="pharmacyPostalCodeSearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                        <div class="mb-3"><label for="pharmacyPhoneSearch">Phone </label>
                                            <input type="text" class="form-control" id="pharmacyPhoneSearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                        <div class="mb-3"><label for="pharmacyFaxSearch">Fax </label>
                                            <input type="text" class="form-control" id="pharmacyFaxSearch" data-on-input="rx.selectPharmacy.filter"/></div>
                                    </div>
                                    <p>Select a pharmacy to add it to the preferred list.</p>
                                </th>
                            </tr>
                            <tr>
                                <td>
                                    <table class="table table-sm">
                                        <tr class="sticky-heading">
                                            <th id="preferredList" class="rx-select-pharmacy-normal">
                                                <div class="rx-preferred-placeholder">
                                                    <b>Add pharmacies from the right side list</b>
                                                </div>
                                            </th>
                                        </tr>
                                        <tr>
                                            <td class="rx-preferred-spacer">&nbsp;</td>
                                        </tr>
                                    </table>
                                </td>
                                <td id="pharmacyListWindow">
                                    <table id="pharmacyList" class="table table-sm table-striped rx-pharmacy-list-table">
                                        <tr class="sticky-heading">
                                            <th><fmt:message key="SelectPharmacy.table.pharmacyName"/></th>
                                            <th><fmt:message key="SelectPharmacy.table.address"/></th>
                                            <th><fmt:message key="SelectPharmacy.table.city"/></th>
                                            <th><fmt:message key="SelectPharmacy.table.postalCode"/></th>
                                            <th><fmt:message key="SelectPharmacy.table.phone"/></th>
                                            <th><fmt:message key="SelectPharmacy.table.fax"/></th>
                                            <th></th>
                                            <th></th>
                                        </tr>
                                        <c:forEach items="${page.pharmacies}" var="pharmacy">
                                            <tr class="pharmacyItem" pharmId="${carlos:forHtmlAttribute(pharmacy.id)}"
                                                data-on-click="rx.selectPharmacy.choose">
                                                <td class="pharmacyName">
                                                    <button type="button" class="btn btn-link p-0"><carlos:encode value="${pharmacy.name}"/></button>
                                                </td>
                                                <td class="address"><carlos:encode value="${pharmacy.address}"/></td>
                                                <td class="city rx-select-pharmacy-nowrap"><carlos:encode value="${pharmacy.city}"/></td>
                                                <td class="postalCode rx-select-pharmacy-nowrap"><carlos:encode value="${pharmacy.postalCode}"/></td>
                                                <td class="phone rx-select-pharmacy-nowrap"><carlos:encode value="${pharmacy.phone1}"/></td>
                                                <td class="fax rx-select-pharmacy-nowrap"><carlos:encode value="${pharmacy.fax}"/></td>
                                                <c:if test="${page.canEditPharmacy}">
                                                    <td class="pharmacy-action">
                                                        <button type="button"
                                                                data-on-click="rx.selectPharmacy.edit"
                                                                data-pharm-id="${carlos:forHtmlAttribute(pharmacy.id)}"><fmt:message key="SelectPharmacy.editLink"/></button>
                                                    </td>
                                                    <td class="pharmacy-action">
                                                        <button type="button" class="deletePharm"
                                                                data-on-click="rx.selectPharmacy.delete"><fmt:message key="SelectPharmacy.deleteLink"/></button>
                                                    </td>
                                                </c:if>
                                            </tr>
                                        </c:forEach>
                                    </table>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </form>
    </div>

    <div class="modal fade" id="pharmacyModal" tabindex="-1" aria-labelledby="pharmacyModalLabel" aria-hidden="true">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title" id="pharmacyModalLabel">Pharmacy</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body p-0">
                    <iframe title="<fmt:message key="ManagePharmacy.title"/>" id="pharmacyModalIframe" class="rx-pharmacy-modal-iframe"></iframe>
                </div>
            </div>
        </div>
    </div>

    </body>
</html>
