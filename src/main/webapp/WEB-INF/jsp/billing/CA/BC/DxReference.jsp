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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<div>
    <c:if test="${not empty page.dxList}">
        <select class="form-select" size="10" style="width:100%;height:100%;">
            <c:forEach items="${page.dxList}" var="dx">
                <option data-on-click="billing.dxReference.pick"
                        data-dx="${carlos:forHtmlAttribute(dx.dx)}"
                        title="${carlos:forHtmlAttribute(dx.desc)}">
                    <carlos:encode value="${dx.dx}"/> - <carlos:encode value="${dx.numMonthSinceDate}"/>m
                </option>
            </c:forEach>
        </select>
    </c:if>
</div>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/billing/CA/BC/dxReference.js" defer="defer"/>
