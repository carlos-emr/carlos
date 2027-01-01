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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%-- Partial HTML fragment loaded into the week setting page to preview a day template. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<table border="1" bgcolor="#486ebd" width="100%">
    <c:forEach var="slot" items="${page.slots}">
    <tr>
        <td style="color: white; font-size: xx-small" align="RIGHT"
            bgcolor="${slot.hourRow ? '#3EA4E1' : '#00A488'}" width="5%" NOWRAP><b>
            <carlos:encode value="${slot.timeLabel}"/>&nbsp;</b>
        </td>
        <td style="font-size: xx-small; color: ${carlos:forHtmlAttribute(slot.textColor)}" width="1%"
            bgcolor="${carlos:forHtmlAttribute(slot.backgroundColor)}"
            title="${carlos:forHtmlAttribute(slot.description)}">
            <carlos:encode value="${slot.code}"/>
        </td>
    </tr>
    </c:forEach>
</table>
