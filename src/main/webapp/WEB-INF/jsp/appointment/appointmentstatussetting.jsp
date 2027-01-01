<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Appointment Status Settings

    Purpose:
      Lists appointment statuses and provides the administration controls used
      to edit, reset, enable, and disable them.

    Features:
      Encoded status rendering, edit links, action feedback, and CSRF-protected
      POST forms for reset and activation changes.

    Request attributes:
      allStatus - appointment statuses rendered in the settings table.
      useStatus - code of a status that is switched off although appointments have it.

    @since 2026-08-07
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title><fmt:message key="admin.appt.status.mgr.title"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
<style>
    .inline-action { display: inline; }
    .link-button { background: none; border: 0; color: #0000EE; cursor: pointer; padding: 0; text-decoration: underline; }
    .status-header { background-color: #486ebd; }
    .status-title { color: #FFFFFF; font-family: Helvetica, sans-serif; text-align: center; white-space: nowrap; }
    .status-reset { color: #CCCCCC; font-family: Helvetica, sans-serif; text-align: right; white-space: nowrap; }
</style>
</head>
<body>
<table border=0 cellspacing=0 cellpadding=0 width="100%">
    <tr class="status-header">
        <th class="status-title"><fmt:message key="admin.appt.status.mgr.title"/></th>
        <th class="status-reset">
            <form class="inline-action" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/apptStatusSettingReset" method="post">
                <button class="link-button" type="submit"><fmt:message key="admin.appt.status.mgr.label.reset"/></button>
            </form>
        </th>
    </tr>
</table>

<carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
<carlos:messages value="${actionMessages}" cssClass="actionMessage"/>


<table class="borderAll" width="100%">
    <tr>
        <th><fmt:message key="admin.appt.status.mgr.label.status"/></th>
        <th><fmt:message key="admin.appt.status.mgr.label.desc"/></th>
        <th><fmt:message key="admin.appt.status.mgr.label.color"/></th>
        <th><fmt:message key="admin.appt.status.mgr.label.enable"/></th>
        <th><fmt:message key="admin.appt.status.mgr.label.active"/></th>
    </tr>
    <c:forEach var="apptStatus" items="${allStatus}" varStatus="row">
        <c:set var="validColor" value="${not empty apptStatus.color and apptStatus.color.matches('#[0-9A-Fa-f]{6}')}"/>
        <tr class="${row.index % 2 == 0 ? 'even' : 'odd'}">
            <td class="nowrap"><carlos:encode value="${apptStatus.status}"/></td>
            <td class="nowrap"><carlos:encode value="${apptStatus.description}"/></td>
            <td class="nowrap" style="background-color: ${validColor ? carlos:forCssString(apptStatus.color) : '#FFFFFF'}"><carlos:encode value="${apptStatus.color}"/></td>
            <td class="nowrap"><carlos:encode value="${apptStatus.active}"/></td>
            <td class="nowrap">
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/apptStatusSettingEdit?id=${carlos:forUriComponent(apptStatus.id)}"><fmt:message key="oscar.appt.status.mgr.label.edit"/></a>
                &nbsp;&nbsp;&nbsp;
                <c:if test="${apptStatus.editable == 1}">
                    <form class="inline-action" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/apptStatusSettingSetActive" method="post">
                        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(apptStatus.id)}"/>
                        <input type="hidden" name="active" value="${apptStatus.active > 0 ? '0' : '1'}"/>
                        <button class="link-button" type="submit">
                            <fmt:message key="${apptStatus.active > 0 ? 'admin.appt.status.mgr.label.disable' : 'admin.appt.status.mgr.label.enableAction'}"/>
                        </button>
                    </form>
                </c:if>
            </td>
        </tr>
    </c:forEach>
</table>
<br>

<c:if test="${not empty useStatus}">
The code [<carlos:encode value="${useStatus}"/>] has been used before, please enable that
status.
</c:if>
</body>
</html>
