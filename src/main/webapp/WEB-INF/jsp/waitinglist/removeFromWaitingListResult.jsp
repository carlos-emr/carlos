<%--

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

--%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<%--
    Purpose:
        Render the post-remove popup result for waiting-list removals.

    Features:
        Reloads the opener window so the waiting-list view reflects the removal.
        Closes the popup after the parent window refresh is triggered.

    Parameters:
        None.

    @since 2026-04 waiting-list JSP gating hardening
--%>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/waitinglist/removeFromWaitingListResult.js" defer="defer"/>
    <title><fmt:message key='oscarwaitinglist.removeFromWaitingListResult.title'/></title>
</head>
<body>
<table data-start="waitinglist.removed">
    <tr>
        <td><fmt:message key='oscarwaitinglist.removeFromWaitingListResult.update'/></td>
    </tr>
</table>
</body>
</html>
