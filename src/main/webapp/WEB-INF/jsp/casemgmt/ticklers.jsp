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


<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<c:if test="${page.canReadTicklers()}">
<table width="100%" border="0" cellpadding="0" cellspacing="1"
       bgcolor="#C0C0C0">
    <tr class="title">
        <th>Provider Name</th>
        <th>Date</th>
        <th>Priority</th>
        <th>Task Assigned To</th>
        <th>Status</th>
        <th>Message</th>
    </tr>

    <c:forEach var="tickler" items="${page.ticklers()}">
        <tr bgcolor="${tickler.evenRow() ? '#EEEEFF' : 'white'}" align="center">
            <td style="${tickler.overdue() ? 'color:red;' : ''}"><carlos:encode value="${tickler.providerName()}"/></td>
            <td style="${tickler.overdue() ? 'color:red;' : ''}"><carlos:encode value="${tickler.serviceDateLabel()}"/></td>
            <td style="${tickler.overdue() ? 'color:red;' : ''}"><carlos:encode value="${tickler.priority()}"/></td>
            <td style="${tickler.overdue() ? 'color:red;' : ''}"><carlos:encode value="${tickler.assigneeName()}"/></td>
            <td style="${tickler.overdue() ? 'color:red;' : ''}"><carlos:encode value="${tickler.status()}"/></td>
            <td style="${tickler.overdue() ? 'color:red;' : ''}" align="left"><carlos:encode value="${tickler.message()}"/></td>
        </tr>
    </c:forEach>
    <tr>
        <td colspan="9"><carlos:encode value="${fn:length(page.ticklers())}"/>
            ticklers found.
        </td>
    </tr>
</table>
</c:if>
