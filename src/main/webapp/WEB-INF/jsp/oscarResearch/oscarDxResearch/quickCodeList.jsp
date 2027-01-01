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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:if test="${not empty page.quickLists}">
    <table>
        <tr>
            <c:forEach var="quickList" items="${page.quickLists}">
                <td>
                    <table>
                        <tr>
                            <td colspan="2"><b><carlos:encode value='${quickList.name}'/></b><c:if test="${quickList.allInPatientDx}"> <p><i>All items already in patient's Dx</i></p></c:if></td>
                        </tr>
                        <c:forEach var="code" items="${quickList.items}">
                            <tr>
                                <td><input type="checkbox" name="xml_research"
                                           value="<carlos:encode value='${code.type}' context="htmlAttribute"/>,<carlos:encode value='${code.dxSearchCode}' context="htmlAttribute"/>"/></td>
                                <td><carlos:encode value='${code.description}'/></td>
                            </tr>
                        </c:forEach>
                    </table>
                </td>
            </c:forEach>
        </tr>
    </table>
</c:if>
