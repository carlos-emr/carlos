<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.securityrecord.formPassword" var="passwordLabel"/>
<fmt:message key="admin.securityrecord.msgIsRequired" var="isRequiredMessage"/>
<fmt:message key="provider.providerchangepassword.errorConfirmPasswordMismatch" var="passwordNotConfirmedMessage"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <title>Update MCEDT Password</title>
    <carlos:stylesheet href="/mcedt/mailbox/css/mcedt.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mcedt/changepass.js" defer="defer"/>
</head>
<body>
<div class="greyBox"
     data-start="mcedt.changepass"
     data-home-address="${pageContext.request.contextPath}/mcedt/kaimcedt"
     data-password-required="${carlos:forHtmlAttribute(passwordLabel)} ${carlos:forHtmlAttribute(isRequiredMessage)}"
     data-password-mismatch="${carlos:forHtmlAttribute(passwordNotConfirmedMessage)}"
     data-password-changed="${carlos:forHtmlAttribute(page.passwordChanged)}"
     data-password-changed-message="EDT Password has been changed successfully.">
    <div class="center">
        <div class="row" style="text-align: center;">
            <h1>Update MCEDT Password</h1>
        </div>

        <div class="center" style="width:45%">
            <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
            <form action="${pageContext.request.contextPath}/mcedt/kaichpassChangePassword" method="post"
                  data-on-submit="mcedt.changepass.validate">
                <table class="password" role="presentation">
                    <tr>
                        <td><label class="inline" for="userName">User Name:</label></td>
                        <td><input type="text" class="readonly" id="userName"
                                   value="${carlos:forHtmlAttribute(page.userName)}" readonly></td>
                    </tr>
                    <tr>
                        <td><label class="inline" for="password">New Password:</label></td>
                        <td><input name="password" type="password" id="password"></td>
                    </tr>
                    <tr>
                        <td><label class="inline" for="conPassword">Confirm Password:</label></td>
                        <td><input name="conPassword" type="password" id="conPassword"></td>
                    </tr>
                    <tr>
                        <td colspan="2">
                            <button type="submit" class="noBorder greenBox flatLink font12 rightMargin5">
                                Update Password
                            </button>
                            <button type="button" class="noBorder blackBox flatLink font12"
                                    data-on-click="mcedt.changepass.cancel"
                                    data-href="${pageContext.request.contextPath}/mcedt/kaimcedt">
                                Cancel
                            </button>
                        </td>
                    </tr>
                </table>
            </form>
        </div>
    </div>
</div>
</body>
</html>
