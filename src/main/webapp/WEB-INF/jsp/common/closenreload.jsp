<%--
    Copyright (c) 2025. Magenta Health. All Rights Reserved.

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
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ page session="false" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title>Closing Window</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/common/closenreload.js" defer="defer"/>
</head>
<c:set var="resolvedParentAjaxId" value="${not empty param.parentAjaxId ? param.parentAjaxId : parentAjaxId}"/>
<body data-start="common.closenreload" data-parent-ajax-id="${carlos:forHtmlAttribute(resolvedParentAjaxId)}">
<p class="align-center">Closing Window, Please Wait....</p>
Click
<button type="button" class="link-button" data-on-click="close-window">here</button>
to close this window.
</body>
</html>