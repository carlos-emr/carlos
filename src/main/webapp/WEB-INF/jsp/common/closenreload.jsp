<%--
    Copyright (c) 2025. Magenta Health. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">


<%@ page session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
</head>
<body>
<c:set var="parentAjaxId" value="${not empty param.parentAjaxId ? param.parentAjaxId : parentAjaxId}" />
<center>Closing Window, Please Wait....</center>
<script type="text/javascript" language="javascript">
    // Let shared scripts finish loading before the save response closes this window.
    document.addEventListener('DOMContentLoaded', function () {
        const parentAjaxId = "<carlos:encode value='${parentAjaxId}' context="javaScriptBlock"/>";
        if (window.opener && !window.opener.closed) {
            if (parentAjaxId !== "") {
                window.opener.reloadNav(parentAjaxId);
            } else {
                window.opener.location.reload();
            }
            window.opener.focus();
        }
        window.close();
    }, {once: true});
</script>
Click
<a href="javascript:window.close();">here</a>
to close this window.
</body>
</html>