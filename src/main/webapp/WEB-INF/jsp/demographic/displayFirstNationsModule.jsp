<%--

    Copyright 2015. Trimara Corporation. All Rights Reserved.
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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<ul>
    <li><strong>First Nation Identity (INAC)</strong></li>
    <li>
        <span class="label">Status Number:</span>
        <span class="info">${carlos:forHtml(firstNationsDisplay.statusNum)}</span>
    </li>
    <c:if test="${not firstNationsDisplay.showBandNumberOnly}">
        <li>
            <span class="label">First Nation Community: </span>
            <span class="info">${carlos:forHtml(firstNationsDisplay.community)}</span>
        </li>
        <li>
            <span class="label">Family Number: </span>
            <span class="info">${carlos:forHtml(firstNationsDisplay.familyNumber)}</span>
        </li>
        <li>
            <span class="label">Family Position: </span>
            <span class="info">${carlos:forHtml(firstNationsDisplay.familyPosition)}</span>
        </li>
    </c:if>
    <li>
        <span class="label">First Nation Status: </span>
        <span class="info">${carlos:forHtml(firstNationsDisplay.ethnicityLabel)}</span>
    </li>
</ul>
