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
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/provider/providerChangePassword.js" defer="defer"/>
        <title><fmt:message key="provider.providerchangepassword.title"/></title>
        <style>
            body {
                margin: 0;
            }
            .pwd-header {
                width: 100%;
                border-collapse: collapse;
                background-color: #486ebd;
            }
            .pwd-header th {
                text-align: center;
                white-space: nowrap;
                font-family: Helvetica, Arial, sans-serif;
                color: #ffffff;
                padding: 4px;
            }
            .pwd-error {
                color: red;
                font-weight: bold;
            }
            .pwd-instructions {
                width: 100%;
                border-collapse: collapse;
                background-color: #eeeeee;
                font-family: Arial, sans-serif;
                font-size: small;
            }
            .pwd-instructions td {
                padding: 2px;
            }
            .pwd-form-table {
                width: 100%;
                border-collapse: collapse;
                font-family: Arial, sans-serif;
            }
            .pwd-form-table td {
                padding: 4px;
            }
            .pwd-label-cell {
                width: 50%;
                text-align: right;
            }
            .pwd-hint {
                font-size: x-small;
            }
            .pwd-actions {
                width: 100%;
                border-collapse: collapse;
                background-color: #486ebd;
            }
            .pwd-actions td {
                text-align: center;
                padding: 4px;
            }
        </style>
    </head>

    <body>
    <form name="updatepassword" method="post"
          action="${pageContext.request.contextPath}/provider/ViewProviderUpdatePassword"
          data-start="provider.changePassword"
          data-settings="${carlos:forJsonAttribute(page.settings)}"
          data-on-submit="provider.checkPasswordPolicy">
        <table class="pwd-header" role="presentation">
            <tr>
                <td class="heading-cell" style="text-align:center;white-space:nowrap;font-family:Helvetica,Arial,sans-serif;color:#ffffff;font-weight:bold;padding:4px;"><fmt:message key="provider.providerchangepassword.description"/></td>
            </tr>
        </table>

        <p class="pwd-error"><carlos:encode value="${page.errorMessage}" context="html"/></p>

        <table class="pwd-instructions" role="presentation">
            <tr>
                <td><fmt:message key="provider.providerchangepassword.msgInstructions"/> <strong><fmt:message key="provider.providerchangepassword.msgUpdate"/></strong> <fmt:message key="provider.providerchangepassword.msgClickButton"/></td>
            </tr>
        </table>

        <table class="pwd-form-table" role="presentation">
            <tr>
                <td class="pwd-label-cell"><label for="oldpassword"><fmt:message key="provider.providerchangepassword.msgEnterOld"/> &nbsp;<strong><fmt:message key="provider.providerchangepassword.formCurrPassword"/>:</strong></label></td>
                <td><input type="password" id="oldpassword" name="oldpassword" value="" size="20" maxlength="32" data-start="focus-and-select"></td>
            </tr>
            <tr>
                <td class="pwd-label-cell"><label for="mypassword"><fmt:message key="provider.providerchangepassword.msgChooseNew"/> &nbsp;<strong><fmt:message key="provider.providerchangepassword.formNewPassword"/>:</strong></label></td>
                <td><input type="password" id="mypassword" name="mypassword" value="" size="20" maxlength="32"> <span class="pwd-hint">(<fmt:message key="provider.providerchangepassword.msgAtLeast"/> <carlos:encode value="${page.passwordMinLength}"/> <fmt:message key="provider.providerchangepassword.msgSymbols"/>)</span></td>
            </tr>
            <tr>
                <td class="pwd-label-cell"><label for="confirmpassword"><fmt:message key="provider.providerchangepassword.msgConfirm"/> &nbsp;<strong><fmt:message key="provider.providerchangepassword.formNewPassword"/>:</strong></label></td>
                <td><input type="password" id="confirmpassword" name="confirmpassword" value="" size="20" maxlength="32"> <span class="pwd-hint">(<fmt:message key="provider.providerchangepassword.msgAtLeast"/> <carlos:encode value="${page.passwordMinLength}"/> <fmt:message key="provider.providerchangepassword.msgSymbols"/>)</span></td>
            </tr>

            <c:if test="${page.pinEnabled}">
            <tr>
                <td class="pwd-label-cell"><label for="pin"><fmt:message key="provider.providerchangepassword.msgEnterOld"/>&nbsp;<strong><fmt:message key="provider.providerchangepassword.currentPIN"/>:</strong></label></td>
                <td><input type="password" id="pin" name="pin" value="" size="20" maxlength="32"></td>
            </tr>
            <tr>
                <td class="pwd-label-cell"><label for="newpin"><fmt:message key="provider.providerchangepassword.msgChooseNew"/>&nbsp;<strong><fmt:message key="provider.providerchangepassword.newPIN"/>:</strong></label></td>
                <td><input type="password" id="newpin" name="newpin" value="" size="20" maxlength="32"> <span class="pwd-hint">(<fmt:message key="provider.providerchangepassword.msgAtLeast"/> <carlos:encode value="${page.pinMinLength}"/> <fmt:message key="provider.providerchangepassword.msgSymbols"/>)</span></td>
            </tr>
            <tr>
                <td class="pwd-label-cell"><label for="confirmpin"><fmt:message key="provider.providerchangepassword.msgConfirm"/>&nbsp;<strong><fmt:message key="provider.providerchangepassword.newPIN"/>:</strong></label></td>
                <td><input type="password" id="confirmpin" name="confirmpin" value="" size="20" maxlength="32"> <span class="pwd-hint">(<fmt:message key="provider.providerchangepassword.msgAtLeast"/> <carlos:encode value="${page.pinMinLength}"/> <fmt:message key="provider.providerchangepassword.msgSymbols"/>)</span></td>
            </tr>
            </c:if>
        </table>

        <table class="pwd-actions" role="presentation">
            <tr>
                <td>
                    <input type="submit" value="<fmt:message key='provider.providerchangepassword.btnSubmit'/>">
                    &nbsp;&nbsp;&nbsp;
                    <input type="reset" value="<fmt:message key='global.btnBack'/>" data-on-click="close-window">
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
