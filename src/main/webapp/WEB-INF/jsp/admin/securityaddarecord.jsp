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
    Purpose:
        Add a Login Record form (Administration > User Management): creates a provider's login.

    Features:
        Provider dropdown limited to active providers without a login (site-scoped on multisite
        installs). Role dropdown with no preselection, listing the roles Assign Role to Provider
        would offer this administrator (#2689). Client-side checks live in /js/admin/securityAddRecord.js;
        LoginRecordAddService and ProviderLoginCreationService are authoritative.

    Model:
        page (SecurityAddFormViewModel)

    @since 2001; role selection added 2026-10-15 (#2689)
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
        <title><fmt:message key="admin.securityaddarecord.title"/></title>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/web.css"/>
        <style>
            /* Style for providers with sec records */
            .providerSecurity1 {
                color: gray;
            }

            /* Style for providers without sec records */
            .providerSecurity0 {
                color: black;
            }

            .mfa-note {
                font-size: x-small;
                color: darkslategray;
                vertical-align: top;
                display: none;
            }
        </style>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${page.calendarLang}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/securityAddRecord.js" defer="defer"/>
    </head>

    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
    <div style="text-align: center;">
        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
            <tr style="background-color: #486ebd;">
                <th style="text-align: center;"><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.securityaddarecord.description"/></span></th>
            </tr>
        </table>
        <form method="post"
              action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/SecurityAddSecurity"
              name="searchprovider"
              data-start="admin.securityAddRecord"
              data-settings="${carlos:forJsonAttribute(page.settings)}"
              data-on-submit="admin.securityAddRecord.submit">

            <table style="border: 0; border-spacing: 0; width: 90%; margin: 0 auto;" role="presentation">
                <tr>
                    <td style="text-align: right;">
                        <label for="user_name"><fmt:message key="admin.securityrecord.formUserName"/></label>:
                    </td>
                    <td style="text-align: left;"><input type="text" name="user_name" id="user_name" size="30" maxlength="30"></td>
                </tr>
                <tr>
                    <td style="text-align: right;">
                        <label for="password"><fmt:message key="admin.securityrecord.formPassword"/></label>:
                    </td>
                    <td style="text-align: left;"><input type="password" id="password" name="password" size="20" maxlength="32" autocomplete="off">
                        <span style="font-size: x-small;">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                        <carlos:encode value="${page.passwordMinLength}"/> <fmt:message key="admin.securityrecord.msgSymbols"/>)</span></td>
                </tr>
                <tr>
                    <td style="text-align: right;">
                        <label for="conPassword"><fmt:message key="admin.securityrecord.formConfirm"/></label>:
                    </td>
                    <td style="text-align: left;"><input type="password" id="conPassword" name="conPassword" size="20" maxlength="32" autocomplete="off"></td>
                </tr>
                <tr>
                    <td style="width: 50%; text-align: right;">
                        <label for="provider_no"><fmt:message key="admin.securityrecord.formProviderNo"/></label>:
                    </td>
                    <td style="text-align: left;"><select name="provider_no" id="provider_no">
                        <option value="">-- select one --</option>
                        <c:forEach var="provider" items="${page.providers}">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.formattedName}"/></option>
                        </c:forEach>
                    </select></td>
                </tr>
                <%-- No option is preselected: the administrator chooses the role explicitly,
                     and only from the roles Assign Role to Provider would let them assign. --%>
                <tr>
                    <td style="text-align: right;"><label for="role_name"><fmt:message key="admin.securityrecord.formRole"/></label>:
                    </td>
                    <td style="text-align: left;"><select name="role_name" id="role_name" aria-required="true">
                        <option value="">-- select one --</option>
                        <c:forEach var="roleName" items="${page.assignableRoles}">
                        <option value="${carlos:forHtmlAttribute(roleName)}"><carlos:encode value="${roleName}"/></option>
                        </c:forEach>
                    </select></td>
                </tr>
                <tr>
                    <td style="text-align: right; white-space: nowrap;"><label for="b_ExpireSet"><fmt:message key="admin.securityrecord.formExpiryDate"/></label>:
                    </td>
                    <td style="text-align: left;"><input type="checkbox" name="b_ExpireSet" id="b_ExpireSet" value="1" checked="checked"/>
                        <label for="date_ExpireDate"><fmt:message key="admin.securityrecord.formDate"/></label>:
                        <input type="text" name="date_ExpireDate" id="date_ExpireDate" value="" size="10" readonly="readonly"/>
                        <img src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" id="date_ExpireDate_cal" alt=""/></td>
                </tr>
                <c:if test="${page.legacyPinEnabled}">
                    <c:choose>
                        <c:when test="${page.newUserPinControl}">
                            <input type="hidden" name="pinIsRequired" value="0"/>
                            <tr>
                                <td style="text-align: right; white-space: nowrap;"><label for="b_RemoteLockSet"><fmt:message key="admin.securityrecord.formRemotePIN"/></label>:
                                </td>
                                <td style="text-align: left;"><input type="checkbox" id="b_RemoteLockSet" name="b_RemoteLockSet" value="1" ${page.caisiEnabled ? '' : 'checked="checked"'}/>
                                    <label for="b_LocalLockSet"><fmt:message key="admin.securityrecord.formLocalPIN"/></label>:
                                    <input type="checkbox" id="b_LocalLockSet" name="b_LocalLockSet" value="1" ${page.caisiEnabled ? 'checked="checked"' : ''}/>
                                </td>
                            </tr>
                        </c:when>
                        <c:otherwise>
                            <input type="hidden" name="pinIsRequired" value="1"/>
                            <input type="hidden" name="b_RemoteLockSet" value="1"/>
                            <input type="hidden" name="b_LocalLockSet" value="1"/>
                        </c:otherwise>
                    </c:choose>
                    <tr>
                        <td style="text-align: right;">
                            <label for="pin"><fmt:message key="admin.securityrecord.formPIN"/></label>:
                        </td>
                        <td style="text-align: left;"><input type="password" id="pin" name="pin" size="6" maxlength="6" autocomplete="off"/>
                            <span style="font-size: x-small;">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                            <carlos:encode value="${page.pinMinLength}"/> <fmt:message key="admin.securityrecord.msgDigits"/>)</span>
                        </td>
                    </tr>
                    <tr>
                        <td style="text-align: right;">
                            <label for="conPin"><fmt:message key="admin.securityrecord.formConfirm"/></label>:
                        </td>
                        <td style="text-align: left;"><input type="password" id="conPin" name="conPin" size="6" maxlength="6" autocomplete="off"/></td>
                    </tr>
                </c:if>
                <c:if test="${not page.mandatoryPasswordReset}">
                    <tr>
                        <td style="text-align: right;"><label for="forcePasswordReset"><fmt:message key="admin.provider.forcePasswordReset"/></label>:
                        </td>
                        <td style="text-align: left;">
                            <select id="forcePasswordReset" name="forcePasswordReset">
                                <option value="1">true</option>
                                <option value="0">false</option>
                            </select>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${page.mfaEnabled}">
                    <tr>
                        <td style="text-align: right;">
                            <fmt:message key="admin.securityAddRecord.mfa.title"/>:
                        </td>
                        <td style="text-align: left;">
                            <label>
                                <input type="checkbox" name="enableMfa" value="1" data-on-change="admin.securityAddRecord.mfaChange"/>
                                <fmt:message key="admin.securityAddRecord.mfa.description"/>
                            </label>
                        </td>
                    </tr>
                    <tr>
                        <td></td>
                        <td style="padding-left: 8px; text-align: left;">
                            <span id="mfaNote" class="mfa-note"><fmt:message key="admin.securityAddRecord.mfa.note"/></span>
                        </td>
                    </tr>
                </c:if>

                <tr>
                    <td colspan="2" style="text-align: center;">
                        <input type="submit" name="subbutton" value="<fmt:message key='admin.securityaddarecord.btnSubmit'/>">
                    </td>
                </tr>
            </table>
        </form>
    </div>
    </body>
</html>
