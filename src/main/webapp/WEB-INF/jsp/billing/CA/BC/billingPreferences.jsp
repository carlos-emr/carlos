<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@page import="java.util.*" %>

<%@ page import="io.github.carlos_emr.carlos.commn.dao.PropertyDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Property" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao" %>
<%@ page import="io.github.carlos_emr.carlos.clinic.ClinicData" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    SystemPreferencesDao systemPreferencesDao = SpringUtils.getBean(SystemPreferencesDao.class);
    PropertyDao propertyDao = SpringUtils.getBean(PropertyDao.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Provider provider = loggedInInfo.getLoggedInProvider();
    BillingPreferencesDAO billingPreferencesDAO = SpringUtils.getBean(BillingPreferencesDAO.class);
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    BillingPreference billingPreference = billingPreferencesDAO.getUserBillingPreference(provider.getProviderNo());
    boolean autoPopulateRefer = propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.auto_populate_refer, provider.getProviderNo());
    // Displayed under the payee unless the provider has turned it off (no row means on).
    boolean invoicePayeeDisplayClinicInfo = propertyDao.findByNameAndProvider(Property.PROPERTY_KEY.invoice_payee_display_clinic, provider.getProviderNo()).isEmpty()
            || propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.invoice_payee_display_clinic, provider.getProviderNo());

%>
<!DOCTYPE HTML>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title></title>

        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"
                type="text/javascript"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet"
              type="text/css"/>


        <style>
            table {
                width: 100%;
            }

        </style>
    </head>
    <body class="BodyStyle">
    <div class="container">
        <form action="${pageContext.request.contextPath}/billing/CA/BC/saveBillingPreferencesAction" method="POST">
            <h2>Billing Preferences</h2>
            <table class="table-sm" id="scrollNumber1">

                <tr>
                    <td class="MainTableRightColumn">
                        <div class="mb-3">
                            <label for="defaultBillingProvider">Select Default Billing Provider:</label>
                            <select name="defaultBillingProvider" class="form-select"
                                         id="defaultBillingProvider">
                                <c:forEach var="billing" items="${billingProviderList}">
                                    <option value="${billing.providerNo}" ${billing.providerNo == defaultBillingProvider ? 'selected' : ''}>
                                            ${billing.fullName}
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
                </tr>
                <tr>

                    <%
                        // Check for a global setting that overrides any per-providers setting
                        boolean globalAutoPopulateRefer = false;
                        List<Property> propertyList = propertyDao.findGlobalByName("auto_populate_refer");
                        if (!propertyList.isEmpty()) {
                            for (Property property : propertyList) {
                                if (property.getValue().equalsIgnoreCase("true")) {
                                    globalAutoPopulateRefer = true;
                                    break;
                                }
                            }
                        }
                    %>
                    <td class="MainTableRightColumn">
                        <label for="autoPopulateRefer" class="form-check form-check-inline">
                            <%-- Disabled only while the clinic-wide setting is on: a disabled box is not posted, and
                                 the save stores the missing value as off. --%>
                            <input type="checkbox" class="form-check-input" id="autoPopulateRefer" name="autoPopulateRefer" value="true"
                                   <%= autoPopulateRefer ? "checked" : "" %> <%= globalAutoPopulateRefer ? "disabled" : "" %>/>
                            Auto-populate Referring Physician on Billing Form</label>
                        <% if (globalAutoPopulateRefer) { %>
                        <p class="text-warning">Note: The Auto-Populate option above cannot be changed per provider,
                            since it is already <b>enabled</b> for all providers.
                            Change this setting at <b>Administration - Billing - Settings.</b></p>
                        <% } %>
                    </td>
                </tr>
                <tr>

                    <td class="MainTableRightColumn">
                        <label for="defaultBillingForm">Select Default Billing Form:</label>
                        <select name="defaultBillingForm" class="form-select"
                                     id="defaultBillingForm">
                            <c:forEach var="billing" items="${billingFormList}">
                                <option value="${billing.formCode}" ${billing.formCode == defaultBillingForm ? 'selected' : ''}>
                                        ${billing.description}
                                </option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>

                    <td class="MainTableRightColumn"><label for="defaultServiceLocation">Select Default Service
                        Location:</label>
                        <select name="defaultServiceLocation" class="form-select"
                                     id="defaultServiceLocation">
                            <c:forEach var="serviceLocation" items="${serviceLocationList}">
                                <option value="${serviceLocation.visitType}" ${serviceLocation.visitType == defaultServiceLocation ? 'selected' : ''}>
                                        ${serviceLocation.description}
                                </option>
                            </c:forEach>
                        </select></td>
                </tr>
                <tr>
                    <td class="MainTableRightColumn">
                        <label for="payeeProviderNo">Select Default Payee (select "Custom" to set a custom
                            payee):</label>
                        <select name="payeeProviderNo" class="form-select" id="payeeProviderNo"
                                     onchange="defaultPayeeSelect()">
                            <c:forEach var="provider" items="${providerList}">
                                <option value="${provider.providerNo}" ${provider.providerNo == payeeProviderNo ? 'selected' : ''}>
                                        ${provider.fullName}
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
                                   name="invoicePayeeDisplayClinicInfo" value="true" <%= invoicePayeeDisplayClinicInfo ? "checked" : "" %>/>
                            Display Clinic Information Under Payee</label>
                    </td>
                </tr>
                <tr>
                    <td class="MainTableRightColumn">
                        <label>Example Payee Information:</label>
                        <div class="tableHeader rowSpacing">(This is the payee info displayed on your private
                            invoices)
                        </div>
                        <table class="table-sm" style="border:thin solid grey;">
                            <%
                                BcPayeeAndClinicDisplayResolver payeeClinicResolver =
                                        new BcPayeeAndClinicDisplayResolver(propertyDao, systemPreferencesDao, providerDao);
                                String payeeInfo = payeeClinicResolver.resolvePayeeInfo(
                                        billingPreference, provider.getProviderNo(), false);
                                BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock clinicBlock =
                                        payeeClinicResolver.resolveClinicDisplay(new ClinicData());
                            %>
                            <tr>
                                <td style="white-space: pre-line;"><carlos:encode value='<%= payeeInfo %>' context="html"/></td>
                            </tr>
                            <% if (invoicePayeeDisplayClinicInfo) { %>
                                <% if (clinicBlock.custom()) { %>
                                    <tr>
                                        <td style="white-space: pre-line;"><carlos:encode value='<%= clinicBlock.customText() %>' context="html"/></td>
                                    </tr>
                                <% } else { %>
                                    <tr>
                                        <td><carlos:encode value='<%= clinicBlock.clinicName() %>' context="html"/></td>
                                    </tr>
                                    <tr>
                                        <td><carlos:encode value='<%= clinicBlock.addressLine() %>' context="html"/></td>
                                    </tr>
                                    <tr>
                                        <td>Telephone: <carlos:encode value='<%= clinicBlock.phone() %>' context="html"/></td>
                                    </tr>
                                    <tr>
                                        <td>Fax: <carlos:encode value='<%= clinicBlock.fax() %>' context="html"/></td>
                                    </tr>
                                <% } %>
                            <% } %>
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

    <script type="text/javascript">
        function defaultPayeeSelect() {
            let invoicePayeeInfoTA = document.getElementById("invoicePayeeInfo");
            let payeeProviderNoSelect = document.getElementById("payeeProviderNo");
            if (payeeProviderNoSelect.value === 'CUSTOM') {
                invoicePayeeInfoTA.disabled = false;
            } else if (payeeProviderNoSelect.value === 'NONE') {
                invoicePayeeInfoTA.disabled = true;
                invoicePayeeInfoTA.value = '';
            } else {
                invoicePayeeInfoTA.disabled = true;
                Array.prototype.forEach.call(payeeProviderNoSelect.options, function (option) {
                    if (option.value === payeeProviderNoSelect.value)
                        invoicePayeeInfoTA.value = option.text;
                });
            }
        }

        defaultPayeeSelect();

        document.addEventListener('DOMContentLoaded', function () {

            const defaultValue = "<%= Property.PROPERTY_VALUE.clinicdefault.name() %>";

            document.getElementById("defaultBillingProvider").addEventListener("change", function () {
                let selected = document.getElementById("defaultBillingProvider").value;
                disableFields(selected);
            })

            function disableFields(selected) {
                // disable other settings whenever a default provider is selected to override.
                if (selected && selected !== defaultValue) {

                    document.getElementById("default-provider-alert").style.display = '';

                } else {

                    document.getElementById("default-provider-alert").style.display = 'none';
                }
            }

            disableFields(document.getElementById("defaultBillingProvider").value);
        })
    </script>
    </body>
</html>
