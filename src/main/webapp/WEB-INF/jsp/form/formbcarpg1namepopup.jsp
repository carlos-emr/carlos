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
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title>Provider List</title>
        <carlos:stylesheet href="/css/receptionistapptstyle.css"/>
        <style>
            body { margin: 0; }
            .popup-header { width: 100%; border: 0; border-spacing: 0; }
            .popup-header th { background-color: #CCCCFF; font-family: Helvetica, sans-serif; }
            .popup-header td { text-align: right; }
            #provider-list { width: 100%; border: 0; background-color: silver; border-spacing: 2px; }
            #provider-list :is(td, th) { padding: 2px; }
            #provider-list th { background-color: #CCCCFF; width: 50%; text-align: center; white-space: nowrap; }
            #provider-list tr[tabindex] { background-color: white; cursor: pointer; }
            #provider-list tr.provider-stripe { background-color: #eeeeff; }
            #provider-list tr[tabindex]:hover,
            #provider-list tr[tabindex]:focus { background-color: pink; }
            #provider-list td { white-space: nowrap; }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcarNamePopup.js" defer="defer"/>
    </head>
    <body data-start="bcar-name-popup" data-field-name="${carlos:forHtmlAttribute(page.fieldName)}">

    <table class="popup-header">
        <tr>
            <th>Provider List</th>
        </tr>
        <tr>
            <td>
                <input type="button" name="Button"
                       value="<fmt:message key='global.btnCancel'/>"
                       data-on-click="close-window"/>
            </td>
        </tr>
    </table>

    <table id="provider-list">
        <tr>
            <th><a href="form/formbcarpg1namepopup?orderby=first_name">First Name</a></th>
            <th><a href="form/formbcarpg1namepopup?orderby=last_name">Last Name</a></th>
        </tr>
        <c:forEach items="${page.providers}" var="provider" varStatus="status">
            <tr class="${status.count % 2 == 0 ? 'provider-stripe' : ''}" tabindex="0"
                data-on-click="bcar-name-popup.select"
                data-on-keydown="bcar-name-popup.keydown"
                data-provider-name="${carlos:forHtmlAttribute(provider.fullName)}">
                <td><carlos:encode value="${provider.firstName}"/></td>
                <td><carlos:encode value="${provider.lastName}"/></td>
            </tr>
        </c:forEach>
    </table>
    <br>

    </body>
</html>
