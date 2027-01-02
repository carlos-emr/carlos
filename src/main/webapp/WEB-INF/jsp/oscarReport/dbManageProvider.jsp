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

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    dbManageProvider.jsp (WEB-INF view)

    View for DbManageProviderController.
    Refreshes the opener window and closes the popup after provider list update.

    Request Attributes (set by DbManageProviderController):
    - action (String): the report action type (e.g. "visitreport")

    @since 2026-04-05
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/manageProviderSaved.js" defer="defer"/>
</head>
<body>
<div data-start="report.manageProviderSaved"
     data-redirect-visit-report="${action eq 'visitreport'}"
     <c:if test="${action eq 'visitreport'}">data-visit-report-url="${pageContext.request.contextPath}/administration?show=visitreport"</c:if>>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">ADD A Provider List</font></th>
        </tr>
    </table>
    <p></p>
    <hr width="90%"/>
    <form><input type="button" value="Close this window" data-on-click="close-window"></form>
</center>
</div>
</body>
</html>
