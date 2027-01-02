<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    Originally written for the Department of Family Medicine, McMaster University.
    Now maintained by the CARLOS EMR Project.
    https://github.com/carlos-emr/carlos

--%>
<%--
    The answer to a save of the Preferences page. Once the preferences are stored, the schedule behind this window learns how its
    links open, is drawn again, and this window closes, see js/provider/preferencesSaved.js. Otherwise it stays and says
    why nothing was stored.

    Model: page (PreferencesSavedViewModel)

    @since 2002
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
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="provider.providerupdatepreference.description"/></title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/preferencesSaved.js" defer="defer"/>
    <style>
        body {
            font-family: Helvetica, Arial, sans-serif;
            text-align: center;
        }

        h1 {
            background: #486ebd;
            color: #fff;
            font-size: 1rem;
            padding: 2px;
        }

        .not-saved {
            color: #b00;
            font-weight: bold;
            padding: 20px;
        }

        .not-saved ul {
            list-style: none;
            padding: 0;
        }
    </style>
</head>
<body>
<h1><fmt:message key="provider.providerupdatepreference.description"/></h1>
<c:choose>
    <c:when test="${page.saved}">
        <div data-start="provider.preferencesSaved" data-navigation-mode="${carlos:forHtmlAttribute(page.navigationMode)}"></div>
    </c:when>
    <c:otherwise>
        <div class="not-saved" role="alert">
            <p><fmt:message key="provider.providerupdatepreference.error"/></p>
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            <p><fmt:message key="provider.providerupdatepreference.error.retry"/></p>
        </div>
    </c:otherwise>
</c:choose>
<button type="button" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
</body>
</html>
