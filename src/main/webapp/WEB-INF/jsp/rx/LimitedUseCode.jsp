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
<%--
    Lists limited-use codes for din. The selected code is applied to the staged card named
    by randomId, leaving other prescriptions unchanged.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:if test="${page.available}">
    <carlos:stylesheet href="/css/rx/limitedUseCode.css"/>
    <carlos:script src="/js/rx/limitedUseCode.js" defer="defer"/>
    <div class="rx-lu-container">
        <table class="rx-lu-table">
            <tr>
                <th colspan="2" class="rx-lu-heading">Limited Use Codes</th>
            </tr>
            <c:forEach items="${page.codes}" var="limitedUseCode">
                <tr>
                    <td class="rx-lu-code-cell">
                        <button type="button" class="rx-link"
                                data-on-click="rx.addLuCode"
                                data-target-id="${carlos:forHtmlAttribute(page.targetId)}"
                                data-lu-code="${carlos:forHtmlAttribute(limitedUseCode.useId)}"><carlos:encode value="${limitedUseCode.useId}" context="html"/></button>&nbsp;
                    </td>
                    <td><carlos:encode value="${limitedUseCode.description}" context="html"/></td>
                </tr>
            </c:forEach>
        </table>
    </div>
</c:if>
