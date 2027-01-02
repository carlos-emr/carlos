<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingPreferences.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingPreferences.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div class="container">
    <form action="${pageContext.request.contextPath}/billing/CA/BC/saveBillingPreferencesAction" method="POST"
          data-start="billing.bc.preferences"
          data-clinic-default="${carlos:forHtmlAttribute(preferencesPage.clinicDefaultValue)}">
        <h2>Billing Preferences</h2>
        <table class="table-sm" id="scrollNumber1">
            <tr>
                <td class="MainTableRightColumn">
                    <div class="mb-3">
                        <label for="defaultBillingProvider">Select Default Billing Provider:</label>
                        <select name="defaultBillingProvider" class="form-select" id="defaultBillingProvider">
                            <c:forEach var="billing" items="${billingProviderList}">
                                <option value="${carlos:forHtmlAttribute(billing.providerNo)}" ${billing.providerNo == defaultBillingProvider ? 'selected' : ''}>
                                    <carlos:encode value="${billing.fullName}"/>
                                </option>
                            </c:forEach>
                        </select>
                        <div id="default-provider-alert" class="alert alert-warning" style="display:none;">Warning:
                            all remaining billing preferences are now overridden by the preferences of this selected
                            Default Billing Provider. Select "Clinic Default" to use your own Billing Preference
                            Settings
                        </div>
                    </div>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="referral"> Select Default Referral Type:</label>
                    <select id="referral" class="form-select" name="referral">
                        <option value="1" ${referral == '1' ? 'selected' : ''}>Refer To</option>
                        <option value="2" ${referral == '2' ? 'selected' : ''}>Refer By</option>
                        <option value="3" ${referral == '3' ? 'selected' : ''}>Neither</option>
                    </select>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="autoPopulateRefer" class="form-check form-check-inline">
                        <%-- Disabled only while the clinic-wide setting is on: a disabled box is not posted, and
                             the save stores the missing value as off. --%>
                        <input type="checkbox" class="form-check-input" id="autoPopulateRefer" name="autoPopulateRefer" value="true"<c:if test="${preferencesPage.autoPopulateRefer}"> checked="checked"</c:if><c:if test="${preferencesPage.globalAutoPopulateRefer}"> disabled="disabled"</c:if>/>
                        Auto-populate Referring Physician on Billing Form</label>
                    <c:if test="${preferencesPage.globalAutoPopulateRefer}">
                        <p class="text-warning">Note: The Auto-Populate option above cannot be changed per provider,
                            since it is already <b>enabled</b> for all providers.
                            Change this setting at <b>Administration - Billing - Settings.</b></p>
                    </c:if>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="defaultBillingForm">Select Default Billing Form:</label>
                    <select name="defaultBillingForm" class="form-select" id="defaultBillingForm">
                        <c:forEach var="billing" items="${billingFormList}">
                            <option value="${carlos:forHtmlAttribute(billing.formCode)}" ${billing.formCode == defaultBillingForm ? 'selected' : ''}>
                                <carlos:encode value="${billing.description}"/>
                            </option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn"><label for="defaultServiceLocation">Select Default Service
                    Location:</label>
                    <select name="defaultServiceLocation" class="form-select" id="defaultServiceLocation">
                        <c:forEach var="serviceLocation" items="${serviceLocationList}">
                            <option value="${carlos:forHtmlAttribute(serviceLocation.visitType)}" ${serviceLocation.visitType == defaultServiceLocation ? 'selected' : ''}>
                                <carlos:encode value="${serviceLocation.description}"/>
                            </option>
                        </c:forEach>
                    </select></td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="payeeProviderNo">Select Default Payee (select "Custom" to set a custom
                        payee):</label>
                    <select name="payeeProviderNo" class="form-select" id="payeeProviderNo"
                            data-on-change="billing.bc.preferences.payeeChange">
                        <c:forEach var="provider" items="${providerList}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${provider.providerNo == payeeProviderNo ? 'selected' : ''}>
                                <carlos:encode value="${provider.fullName}"/>
                            </option>
                        </c:forEach>
                    </select></td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="invoicePayeeInfo">Set Your Payee Information:</label>
                    <textarea rows="4" cols="35" class="form-control" id="invoicePayeeInfo"
                              name="invoicePayeeInfo"><carlos:encode value="${invoicePayeeInfo}"/></textarea>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label for="invoicePayeeDisplayClinicInfo" class="form-check form-check-inline">
                        <input type="checkbox" class="form-check-input" id="invoicePayeeDisplayClinicInfo"
                               name="invoicePayeeDisplayClinicInfo" value="true"<c:if test="${preferencesPage.invoicePayeeDisplayClinicInfo}"> checked="checked"</c:if>/>
                        Display Clinic Information Under Payee</label>
                </td>
            </tr>
            <tr>
                <td class="MainTableRightColumn">
                    <label>Example Payee Information:</label>
                    <div class="tableHeader rowSpacing">(This is the payee info displayed on your private
                        invoices)
                    </div>
                    <table class="table-sm bc-payee-preview">
                        <tr class="table-light">
                            <th scope="col">Please Make Cheque Payable To:</th>
                        </tr>
                        <c:if test="${not empty preferencesPage.examplePayeeInfo}">
                            <tr>
                                <td class="payee-preline"><carlos:encode value="${preferencesPage.examplePayeeInfo}"/></td>
                            </tr>
                        </c:if>
                        <c:if test="${preferencesPage.invoicePayeeDisplayClinicInfo}">
                            <c:choose>
                                <c:when test="${preferencesPage.useCustomClinic}">
                                    <tr>
                                        <td class="payee-preline"><carlos:encode value="${preferencesPage.clinicCustomText}"/></td>
                                    </tr>
                                </c:when>
                                <c:otherwise>
                                    <tr>
                                        <td><carlos:encode value="${preferencesPage.clinicName}"/></td>
                                    </tr>
                                    <tr>
                                        <td><carlos:encode value="${preferencesPage.clinicAddressLine}"/></td>
                                    </tr>
                                    <tr>
                                        <td>Telephone: <carlos:encode value="${preferencesPage.clinicPhone}"/></td>
                                    </tr>
                                    <tr>
                                        <td>Fax: <carlos:encode value="${preferencesPage.clinicFax}"/></td>
                                    </tr>
                                </c:otherwise>
                            </c:choose>
                        </c:if>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowRightColumn">
                    <input type="submit" name="submit" class="btn btn-primary float-end" value="Save"/></td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
