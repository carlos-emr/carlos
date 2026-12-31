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
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE HTML>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.billingSettings.title"/></title>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
    </head>

    <body vlink="#0000FF" class="BodyStyle">

    <h4><fmt:message key="admin.billingSettings.heading"/></h4>
    <oscar:oscarPropertiesCheck property="billregion" value="ON">
        <p><fmt:message key="admin.billingSettings.noOptions"/></p>
    </oscar:oscarPropertiesCheck>
    <c:if test="${not empty settings}">
        <form name="billingSettingsForm" method="post" action="${pageContext.request.contextPath}/admin/BillingSettingsSave">
            <fieldset <c:if test="${not maySave}">disabled</c:if>>
                <table id="displaySettingsTable" class="table table-bordered table-striped table-hover table-sm">
                    <tbody>
                    <tr>
                        <td><fmt:message key="admin.billingSettings.autoPopulateRefer"/>:</td>
                        <td>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" id="auto_populate_refer-true" type="radio" value="true"
                                       name="auto_populate_refer" <c:if test="${settings.autoPopulateReferrer}">checked</c:if>/>
                                <label class="form-check-label" for="auto_populate_refer-true"><fmt:message key="global.yes"/></label>
                            </div>
                            <div class="form-check form-check-inline">
                                <input class="form-check-input" id="auto_populate_refer-false" type="radio" value="false"
                                       name="auto_populate_refer" <c:if test="${not settings.autoPopulateReferrer}">checked</c:if>/>
                                <label class="form-check-label" for="auto_populate_refer-false"><fmt:message key="global.no"/></label>
                            </div>
                        </td>
                    </tr>
                    <tr>
                        <td><label for="bc_default_service_location"><fmt:message key="admin.billingSettings.defaultServiceLocation"/></label></td>
                        <td>
                            <select id="bc_default_service_location" name="bc_default_service_location">
                                <c:forEach var="location" items="${serviceLocations}">
                                    <option value="${carlos:forHtmlAttribute(location.visitType)}"
                                            <c:if test="${location.visitType.equalsIgnoreCase(settings.serviceLocation)}">selected</c:if>>
                                        <carlos:encode value="${location.description}"/>
                                    </option>
                                </c:forEach>
                            </select>
                        </td>
                    </tr>
                    <tr>
                        <td><label for="default_billing_form"><fmt:message key="admin.billingSettings.defaultBillingForm"/></label></td>
                        <td>
                            <select id="default_billing_form" name="default_billing_form">
                                <c:forEach var="form" items="${billingForms}">
                                    <option value="${carlos:forHtmlAttribute(form.formCode)}"
                                            <c:if test="${form.formCode.equalsIgnoreCase(settings.billingForm)}">selected</c:if>>
                                        <carlos:encode value="${form.description}"/>
                                    </option>
                                </c:forEach>
                            </select>
                        </td>
                    </tr>
                    <tr>
                        <td><fmt:message key="admin.billingSettings.clinicInfo"/></td>
                        <td>
                            <div class="form-check">
                                <input type="checkbox" class="form-check-input" id="invoice_use_custom_clinic_info"
                                       name="invoice_use_custom_clinic_info" value="true"
                                       <c:if test="${settings.customClinicInfo}">checked</c:if>/>
                                <label class="form-check-label" for="invoice_use_custom_clinic_info"><fmt:message key="admin.billingSettings.useCustom"/></label>
                            </div>

                            <br>
                            <textarea style="resize: none;" rows="5" id="invoice_custom_clinic_info"
                                      name="invoice_custom_clinic_info" maxlength="250"
                                      <c:if test="${not settings.customClinicInfo}">disabled</c:if>><carlos:encode value="${settings.customClinicInfo ? settings.clinicInfo : clinicAddress}"/></textarea>
                        </td>
                    </tr>
                    </tbody>
                </table>
            </fieldset>
            <c:if test="${maySave}">
                <input type="submit" value="<fmt:message key='global.save'/>"/>
            </c:if>
            <c:if test="${saved}">
                <span style="color:green;"><fmt:message key="admin.billingSettings.saved"/></span>
            </c:if>
        </form>
        <script>
            document.getElementById('invoice_use_custom_clinic_info').addEventListener('change', function () {
                document.getElementById('invoice_custom_clinic_info').disabled = !this.checked;
            });
        </script>
    </c:if>
    </body>
</html>
