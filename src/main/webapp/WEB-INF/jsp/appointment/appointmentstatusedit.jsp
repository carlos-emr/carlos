<%--
    SPDX-License-Identifier: GPL-3.0-or-later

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
    Appointment Status Edit

    Purpose:
      Edits the description and colour of one existing appointment status.

    Features:
      Server- and browser-side validation, an exact-value colour picker, inline
      errors of the save, and a CSRF-protected POST update with a cancel path.

    Parameters:
      id - numeric appointment-status identifier loaded by the controller.

    @since 2026-08-07
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<security:oscarSec roleName="<%=roleName$%>"
                   objectName="_admin,_admin.userAdmin,_admin.schedule" rights="r" reverse="<%=true%>">
    <%response.sendRedirect(request.getContextPath() + "/logoutPage");%>
</security:oscarSec>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/global.js"></script>
    <title><fmt:message key="admin.appt.status.mgr.title"/></title>
    <link rel="stylesheet" type="text/css" media="all" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/extractedFromPages.css"/>
</head>
<body>
<table border=0 cellspacing=0 cellpadding=0 width="100%">
    <tr bgcolor="#486ebd">
        <th align="CENTER" NOWRAP><span style="font-family: Helvetica, sans-serif; color: #FFFFFF;"><fmt:message key="admin.appt.status.mgr.title"/></span></th>
    </tr>
</table>


<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/apptStatusSetting" method="post">
    <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    <input type="hidden" name="dispatch" value="update"/>
    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(id)}"/>
    <table role="presentation">
        <tr>
            <td class="tdLabel"><label for="apptStatus"><fmt:message key="admin.appt.status.mgr.label.status"/>:</label>
            </td>
            <td><input id="apptStatus" type="text" readonly="readonly" value="${carlos:forHtmlAttribute(apptStatus)}" size="40"/></td>
        </tr>
        <tr>
            <td class="tdLabel"><label for="apptDesc"><fmt:message key="admin.appt.status.mgr.label.desc"/>:</label>
            </td>
            <td><input id="apptDesc" type="text" name="apptDesc" value="${carlos:forHtmlAttribute(apptDesc)}" size="40" maxlength="30" required /></td>
        </tr>
        <tr>
            <td class="tdLabel"><label for="old_color"><fmt:message key="admin.appt.status.mgr.label.oldcolor"/>:</label>
            </td>
            <td><input type="text" readonly="true" id="old_color" value="${carlos:forHtmlAttribute(apptOldColor)}" size="40"/>
            </td>
        </tr>
        <tr>
            <td class="tdLabel"><label id="apptColorLabel" for="apptColor"><fmt:message key="admin.appt.status.mgr.label.newcolor"/>:</label>
            </td>
            <td>
                <input type="color" id="apptColorSwatch" aria-labelledby="apptColorLabel"/>
                <input id="apptColor" name="apptColor" value="${carlos:forHtmlAttribute(apptColor)}" size="20"
                       maxlength="7" pattern="#[0-9A-Fa-f]{6}" required/>
            </td>
        </tr>
        <c:if test="${legacyColor}">
            <tr>
                <td></td>
                <td>
                    <input type="checkbox" id="replaceLegacyColor" name="replaceLegacyColor" value="true"/>
                    <label for="replaceLegacyColor"><fmt:message key="admin.appt.status.mgr.label.replaceLegacyColor"/></label>
                </td>
            </tr>
        </c:if>
        <tr>
            <td colspan="2">
                <input type="submit"
                       value="<fmt:message key="io.github.carlos_emr.carlos.appt.status.mgr.label.submit"/>"/>
                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/apptStatusSetting?dispatch=view"><fmt:message key="global.btnCancel"/></a>
            </td>
        </tr>
    </table>
</form>
<script>
    {
        const color = document.getElementById('apptColor');
        const swatch = document.getElementById('apptColorSwatch');
        const replaceLegacy = document.getElementById('replaceLegacyColor');

        // Only the text field is submitted. Opening the editor must preserve a legacy colour.
        swatch.value = color.validity.valid ? color.value : '#ffffff';
        color.addEventListener('input', () => {
            if (color.validity.valid) swatch.value = color.value;
            if (replaceLegacy) replaceLegacy.checked = true;
        });
        swatch.addEventListener('input', () => {
            color.value = swatch.value;
            if (replaceLegacy) replaceLegacy.checked = true;
        });
    }
</script>
</body>
</html>
