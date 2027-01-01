<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="provider.providerDefaultDxCode.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/providerDefaultDxCode.js" defer="defer"/>
</head>
<body>
<form id="preference_form" name="preference_form" action="${pageContext.request.contextPath}/provider/ViewPreferenceAction" method="post">
    <input type="hidden" name="provider_no" id="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
    <input type="hidden" name="new_tickler_warning_window" id="new_tickler_warning_window"
           value="${carlos:forHtmlAttribute(page.ticklerWarningWindow)}"/>
    <table role="presentation" style="margin-left:auto;margin-right:auto;background-color:#f0f0f0;border-collapse:collapse">
        <tr>
            <td>
                <label for="dxCode"><fmt:message key="provider.providerDefaultDxCode.labelDxCode"/></label>&nbsp;&nbsp;
                <input type="text" id="dxCode" name="dxCode" size="5" maxlength="${carlos:forHtmlAttribute(page.maxLength)}"
                       data-on-dblclick="provider.dxCodeSearch"
                       data-field="dxCode"
                       data-search-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingDigSearch"
                       value="${carlos:forHtmlAttribute(page.defaultDxCode)}"/>
                <button type="button" class="link-button"
                        data-on-click="provider.dxCodeSearch"
                        data-field="dxCode"
                        data-search-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingDigSearch"><fmt:message key="provider.providerDefaultDxCode.btnSearch"/></button>
            </td>
        </tr>
        <tr>
            <td>
                <input type="submit" name="submit" value="<fmt:message key='provider.providerDefaultDxCode.btnSave'/>"/>
                &nbsp;&nbsp;&nbsp;&nbsp;
                <input type="button" name="close" value="<fmt:message key='provider.providerDefaultDxCode.btnClose'/>" data-on-click="close-window"/>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
