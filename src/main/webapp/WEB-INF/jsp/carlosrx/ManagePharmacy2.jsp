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
    Opens the clinic pharmacy editor using the page view model prepared by RxPharmacyController.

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
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/validateTextInputs.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/managePharmacy.js" defer="defer"/>
    </head>
    <body data-start="rx.managePharmacy"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>

    <table role="presentation" class="rx-pharmacy-modal-layout rx-layout" id="AutoNumber1">
        <tr>
            <td class="rx-pharmacy-modal-cell" colspan="2">
                <table role="presentation" class="rx-pharmacy-modal-layout rx-layout">
                    <tr>
                        <td>
                            <div class="DivContentSectionHead rx-pharmacy-modal-head">
                                <c:choose>
                                    <c:when test="${not page.hasId}"><fmt:message key="ManagePharmacy.subTitle.add"/></c:when>
                                    <c:otherwise><fmt:message key="ManagePharmacy.subTitle.update"/></c:otherwise>
                                </c:choose>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <form id="pharmacyForm">
                                <table role="presentation">
                                    <tr>
                                        <td>
                                            <input type="hidden" id="pharmacyId" name="pharmacyId"/>
                                            <input type="hidden" id="demographicNo" name="demographicNo"
                                                   value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                            <label for="pharmacyName"><fmt:message key="ManagePharmacy.txtfld.label.pharmacyName"/></label> :
                                        </td>
                                        <td><input type="text" id="pharmacyName" name="pharmacyName"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyAddress"><fmt:message key="ManagePharmacy.txtfld.label.address"/></label> :</td>
                                        <td><input type="text" id="pharmacyAddress" name="pharmacyAddress"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyCity"><fmt:message key="ManagePharmacy.txtfld.label.city"/></label> :</td>
                                        <td><input type="text" id="pharmacyCity" name="pharmacyCity"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyProvince"><fmt:message key="ManagePharmacy.txtfld.label.province"/></label> :</td>
                                        <td><input type="text" id="pharmacyProvince" name="pharmacyProvince"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPostalCode"><fmt:message key="ManagePharmacy.txtfld.label.postalCode"/></label></td>
                                        <td><input type="text" id="pharmacyPostalCode" name="pharmacyPostalCode"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPhone1"><fmt:message key="ManagePharmacy.txtfld.label.phone1"/></label> :</td>
                                        <td><input data-carlos-phone="phone" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyPhone1" name="pharmacyPhone1" aria-describedby="pharmacyPhone1Error"/>
                                            <span id="pharmacyPhone1Error" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyPhone2"><fmt:message key="ManagePharmacy.txtfld.label.phone2"/></label> :</td>
                                        <td><input data-carlos-phone="phone" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyPhone2" name="pharmacyPhone2" aria-describedby="pharmacyPhone2Error"/>
                                            <span id="pharmacyPhone2Error" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyFax"><fmt:message key="ManagePharmacy.txtfld.label.fax"/></label> :</td>
                                        <td><input data-carlos-phone="fax" data-carlos-phone-notes="pharmacyNotes" type="text" id="pharmacyFax" name="pharmacyFax" aria-describedby="pharmacyFaxError"/>
                                            <span id="pharmacyFaxError" role="alert"></span></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyEmail"><fmt:message key="ManagePharmacy.txtfld.label.email"/></label> :</td>
                                        <td><input type="text" id="pharmacyEmail" name="pharmacyEmail"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyServiceLocationId"><fmt:message key="ManagePharmacy.txtfld.label.serviceLocationIdentifier"/></label> :</td>
                                        <td><input type="text" id="pharmacyServiceLocationId" name="pharmacyServiceLocationId"/></td>
                                    </tr>
                                    <tr>
                                        <td><label for="pharmacyNotes"><fmt:message key="ManagePharmacy.txtfld.label.notes"/></label></td>
                                        <td><textarea id="pharmacyNotes" name="pharmacyNotes" rows="4"></textarea></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="button" id="savePharmacyButton"
                                                   data-on-click="rx.managePharmacy.save"
                                                   ${page.submitDisabled ? 'disabled' : ''}
                                                   value="<fmt:message key="ManagePharmacy.submitBtn.label.submit"/>"/>
                                        </td>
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
