<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title><fmt:message key="demographic.demographicswipe.title"/></title>
    <carlos:stylesheet href="/web.css"/>
    <carlos:script src="/js/demographic/card-fill.js"/>
</head>
<body topmargin="0" data-record-load="setfocus" leftmargin="0" rightmargin="0">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align="CENTER" nowrap><font face="Helvetica" color="#FFFFFF"><fmt:message key="demographic.demographicswipe.heading"/></font></th>
    </tr>
</table>
<table border="0" cellpadding="1" cellspacing="0" width="100%" bgcolor="#C4D9E7">
    <tr>
        <td><fmt:message key="demographic.demographicswipe.hin"/> <carlos:encode value="${swipe.hin}" context="html"/>
            <fmt:message key="demographic.demographicswipe.firstName"/> <carlos:encode value="${swipe.firstName}" context="html"/>
            <fmt:message key="demographic.demographicswipe.lastName"/> <carlos:encode value="${swipe.lastName}" context="html"/>
            <fmt:message key="demographic.demographiceditdemographic.formDOB"/>:
            <carlos:encode value="${swipe.dobYear}" context="html"/>-<carlos:encode value="${swipe.dobMonth}" context="html"/>-<carlos:encode value="${swipe.dobDate}" context="html"/>
            <fmt:message key="demographic.demographicswipe.renewDate"/>
            <carlos:encode value="${swipe.endYear}" context="html"/>-<carlos:encode value="${swipe.endMonth}" context="html"/>-<carlos:encode value="${swipe.endDate}" context="html"/>
            <fmt:message key="demographic.demographicswipe.effDate"/>
            <carlos:encode value="${swipe.effYear}" context="html"/>-<carlos:encode value="${swipe.effMonth}" context="html"/>-<carlos:encode value="${swipe.effDate}" context="html"/>
        </td>
    </tr>
</table>
<carlos:script src="/js/demographic/card-transfer.js"
               data-lastname="${swipe.lastName}"
               data-firstname="${swipe.firstName}"
               data-hin="${swipe.hin}"
               data-dobyear="${swipe.dobYear}"
               data-dobmonth="${swipe.dobMonth}"
               data-dobdate="${swipe.dobDate}"
               data-vercode="${swipe.verCode}"
               data-sex="${swipe.sex}"
               data-effyear="${swipe.effYear}"
               data-effmonth="${swipe.effMonth}"
               data-effdate="${swipe.effDate}"
               data-endyear="${swipe.endYear}"
               data-endmonth="${swipe.endMonth}"
               data-enddate="${swipe.endDate}"/>

<br>
<br>
<form><input type="button" name="Button" value="<fmt:message key='demographic.demographicswipe.cancel'/>"
             data-record-click="close"></form>
</body>
</html>
