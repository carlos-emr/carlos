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
    Displays the selected pharmacy's contact and address information using the page view model
    prepared by RxPharmacyController.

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
        <title><fmt:message key="ManagePharmacy.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/carlosrx/styles.css"/>
        <carlos:stylesheet href="/carlosrx/forms.css"/>
        <carlos:stylesheet href="/css/rx/pharmacyModal.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/viewPharmacy.js" defer="defer"/>
    </head>
    <body data-start="rx.viewPharmacy"
          data-settings="${carlos:forJsonAttribute(page.settings)}">

    <table role="presentation" class="rx-pharmacy-modal-layout rx-layout" id="AutoNumber1">
        <tr>
            <td class="rx-pharmacy-modal-cell" colspan="2">
                <table role="presentation" class="rx-pharmacy-modal-layout rx-layout">
                    <tr>
                        <td>
                            <div class="DivContentSectionHead rx-pharmacy-modal-head">
                                View Pharmacy Information
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form id="pharmacyForm">
                                <table role="presentation" class="rx-pharmacy-view-table">
                                    <tr>
                                        <td>
                                            <input type="hidden" id="pharmacyId" name="pharmacyId"/>
                                            <input type="hidden" id="demographicNo" name="demographicNo"
                                                   value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                            <fmt:message key="ManagePharmacy.txtfld.label.pharmacyName"/> :
                                        </td>
                                        <td><span id="pharmacyName"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.address"/> :</td>
                                        <td><span id="pharmacyAddress"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.city"/> :</td>
                                        <td><span id="pharmacyCity"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.province"/> :</td>
                                        <td><span id="pharmacyProvince"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.postalCode"/> :</td>
                                        <td><span id="pharmacyPostalCode"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.phone1"/> :</td>
                                        <td><span id="pharmacyPhone1"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.phone2"/> :</td>
                                        <td><span id="pharmacyPhone2"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.fax"/> :</td>
                                        <td><span id="pharmacyFax"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.email"/> :</td>
                                        <td><span id="pharmacyEmail"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.serviceLocationIdentifier"/> :</td>
                                        <td><span id="pharmacyServiceLocationId"></span></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="ManagePharmacy.txtfld.label.notes"/> :</td>
                                        <td><p id="pharmacyNotes"></p></td>
                                    </tr>
                                </table>
                            </form>
                        </td>
                    </tr>
                    <tr class="rx-pharmacy-modal-spacer">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
