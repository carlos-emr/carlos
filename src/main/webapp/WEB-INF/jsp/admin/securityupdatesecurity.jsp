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
    Purpose: Edit a Security (login) Record form (/admin/ViewSecurityUpdateSecurity).
    Access is enforced by LoginRecordController#showEditForm.
    Model: page (SecurityEditFormViewModel).
    Script: /js/admin/securityUpdateSecurity.js.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.securityupdatesecurity.title"/></title>
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/web.css"/>
        <style>
            .mfa-reset-link {
                margin-left: 4px;
                font-size: small;
                color: blue;
                text-decoration: underline;
                cursor: pointer;
            }
            .mfa-note {
                font-size: x-small;
                color: darkslategray;
                vertical-align: top;
            }
        </style>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${page.calendarLang}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/admin/securityUpdateSecurity.js" defer="defer"/>
    </head>

    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
    <div style="text-align: center;">
        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
            <tr style="background-color: #486ebd;">
                <th style="text-align: center;"><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.securityupdatesecurity.description"/></span></th>
            </tr>
        </table>
        <form method="post"
              action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/SecurityUpdate"
              name="updatearecord"
              data-start="admin.securityUpdateSecurity"
              data-settings="${carlos:forJsonAttribute(page.settings)}"
              data-on-submit="admin.securityUpdateSecurity.submit">
            <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
                <c:choose>
                    <c:when test="${not page.found}">
                        <tr>
                            <td><fmt:message key="admin.securityupdatesecurity.msgFailed"/></td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <tr>
                            <td style="width: 50%; text-align: right;"><label for="user_name"><fmt:message key="admin.securityrecord.formUserName"/>:</label></td>
                            <td style="text-align: left;"><input type="text" id="user_name" name="user_name" maxlength="30"
                                                                 value="${carlos:forHtmlAttribute(page.userName)}"></td>
                        </tr>
                        <tr>
                            <td style="text-align: right; white-space: nowrap;"><label for="password"><fmt:message key="admin.securityrecord.formPassword"/>:</label></td>
                            <td style="text-align: left;">
                                <input type="password" id="password" name="password" value="*********" autocomplete="new-password" aria-describedby="passwordLengthHelp">
                                <span style="font-size: x-small;">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                                <carlos:encode value="${page.passwordMinLength}"/> <fmt:message key="admin.securityrecord.msgSymbols"/>)</span>
                                <fmt:message key="admin.securityupdate.msgMaximumCharacters" var="maxCharsText">
                                    <fmt:param value="${page.maxPasswordLength}"/>
                                </fmt:message>
                                <div id="passwordLengthHelp"><carlos:encode value="${maxCharsText}"/></div>
                            </td>
                        </tr>
                        <tr>
                            <td style="text-align: right;"><label for="conPassword"><fmt:message key="admin.securityrecord.formConfirm"/>:</label></td>
                            <td style="text-align: left;"><input type="password" id="conPassword" name="conPassword" value="*********" autocomplete="new-password" aria-describedby="passwordLengthHelp"></td>
                        </tr>
                        <tr>
                            <td style="text-align: right;"><fmt:message key="admin.securityrecord.formProviderNo"/>:</td>
                            <td style="text-align: left;"><carlos:encode value="${page.providerNo}"/>
                                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"></td>
                        </tr>
                        <tr>
                            <td style="text-align: right; white-space: nowrap;"><label for="b_ExpireSet"><fmt:message key="admin.securityrecord.formExpiryDate"/>:</label></td>
                            <td style="text-align: left;">
                                <input type="checkbox" id="b_ExpireSet" name="b_ExpireSet" value="1" ${page.expireSet ? 'checked="checked"' : ''}>
                                <label for="date_ExpireDate"><fmt:message key="admin.securityrecord.formDate"/>:</label>
                                <input type="text" name="date_ExpireDate" id="date_ExpireDate"
                                       value="${carlos:forHtmlAttribute(page.dateExpireDate)}" size="10" readonly="readonly"/>
                                <img src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" id="date_ExpireDate_cal" alt=""/>
                            </td>
                        </tr>

                        <c:if test="${page.legacyPinEnabled}">
                            <tr>
                                <td style="text-align: right; white-space: nowrap;">
                                    <%-- Posted only while the lock checkboxes are editable: an unticked or disabled
                                         checkbox is not submitted, so the server needs this marker. --%>
                                    <input type="hidden" name="lockFlagsEditable" value="1" ${page.lockFlagsDisabled ? 'disabled="disabled"' : ''}>
                                    <label for="b_RemoteLockSet"><fmt:message key="admin.securityrecord.formRemotePIN"/>:</label>
                                </td>
                                <td style="text-align: left;">
                                    <input type="checkbox" id="b_RemoteLockSet" name="b_RemoteLockSet" value="1"
                                           ${page.lockFlagsDisabled ? 'disabled="disabled"' : ''}
                                           ${page.remoteLockSet ? 'checked="checked"' : ''}>
                                    <label for="b_LocalLockSet"><fmt:message key="admin.securityrecord.formLocalPIN"/>:</label>
                                    <input type="checkbox" id="b_LocalLockSet" name="b_LocalLockSet" value="1"
                                           ${page.lockFlagsDisabled ? 'disabled="disabled"' : ''}
                                           ${page.localLockSet ? 'checked="checked"' : ''}>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right; white-space: nowrap;"><label for="pin"><fmt:message key="admin.securityrecord.formPIN"/>:</label></td>
                                <td style="text-align: left;">
                                    <input type="password" id="pin" name="pin" value="****"
                                           ${page.lockFlagsDisabled ? 'disabled="disabled"' : ''} size="6" maxlength="6">
                                    <span style="font-size: x-small;">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                                    <carlos:encode value="${page.pinMinLength}"/> <fmt:message key="admin.securityrecord.msgDigits"/>)</span>
                                </td>
                            </tr>
                            <tr>
                                <td style="text-align: right;"><label for="conPin"><fmt:message key="admin.securityrecord.formConfirm"/>:</label></td>
                                <td style="text-align: left;">
                                    <input type="password" id="conPin" name="conPin" value="****"
                                           ${page.lockFlagsDisabled ? 'disabled="disabled"' : ''} size="6" maxlength="6"/>
                                </td>
                            </tr>
                        </c:if>

                        <c:if test="${not page.mandatoryPasswordReset}">
                            <tr>
                                <td style="text-align: right;"><label for="forcePasswordReset"><fmt:message key="admin.provider.forcePasswordReset"/>:</label></td>
                                <td style="text-align: left;">
                                    <select id="forcePasswordReset" name="forcePasswordReset">
                                        <option value="1" ${page.forcePasswordReset eq true ? 'selected="selected"' : ''}>true</option>
                                        <option value="0" ${page.forcePasswordReset eq false ? 'selected="selected"' : ''}>false</option>
                                    </select>
                                </td>
                            </tr>
                        </c:if>

                        <c:if test="${page.mfaEnabled}">
                            <tr>
                                <td style="text-align: right;"><fmt:message key="admin.securityAddRecord.mfa.title"/>:</td>
                                <td style="text-align: left;">
                                    <label>
                                        <input type="checkbox" name="enableMfa" value="1"
                                               data-on-change="admin.securityUpdateSecurity.mfaChange"
                                               ${page.usingMfa ? 'checked="checked"' : ''}/>
                                        <fmt:message key="admin.securityAddRecord.mfa.description"/>
                                    </label>
                                    <c:if test="${page.showResetMfaLink}">
                                        <a id="resetMfaLink" href="#" class="mfa-reset-link"
                                           data-on-click="admin.securityUpdateSecurity.resetMfa"
                                           data-security-id="${carlos:forHtmlAttribute(page.securityNo)}"><fmt:message key="admin.securityAddRecord.mfa.reset.link"/></a>
                                    </c:if>
                                </td>
                            </tr>
                            <tr>
                                <td></td>
                                <td style="padding-left: 8px; text-align: left;">
                                    <span id="mfaNote" class="mfa-note" style="display: ${page.showMfaNote ? 'inline' : 'none'};">
                                        <fmt:message key="admin.securityAddRecord.mfa.note"/></span>
                                </td>
                            </tr>
                        </c:if>

                        <tr>
                            <td colspan="2" style="text-align: center;">
                                <input type="hidden" name="security_no" value="${carlos:forHtmlAttribute(page.securityNo)}">
                                <%-- Version of the login this form shows (SecurityEditVersion): refuses stale saves. --%>
                                <input type="hidden" name="securityVersion" value="${carlos:forHtmlAttribute(page.securityVersion)}">
                                <input type="submit" name="subbutton" value="<fmt:message key='admin.securityupdatesecurity.btnSubmit'/>">
                                <input type="button" value="<fmt:message key='admin.securityupdatesecurity.btnDelete'/>"
                                       data-on-click="admin.securityUpdateSecurity.delete">
                            </td>
                        </tr>
                    </c:otherwise>
                </c:choose>
            </table>
        </form>
        <c:if test="${page.found}">
            <form id="deleteSecurityForm" method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/SecurityDelete" style="display:none">
                <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(page.securityNo)}">
            </form>
        </c:if>
    </div>
    </body>
</html>
