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
    Shows interactions for the authorised patient's staged prescriptions. Uses the workspace
    interaction results and distinguishes a failed check from an empty list.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:stylesheet href="/css/rx/interactionDisplay.css"/>
<c:choose>
    <c:when test="${not empty page.rows}">
        <c:forEach items="${page.rows}" var="interaction">
            <div class="rx-interaction-card ${carlos:forHtmlAttribute(interaction.severityClass)}">
                <carlos:encode value="${interaction.affectingDrug}" context="html"/>
                <carlos:encode value="${interaction.effectLabel}" context="html"/>
                <carlos:encode value="${interaction.affectedDrug}" context="html"/>
                &nbsp;&nbsp;&nbsp;&nbsp;SIGNIFICANCE = <carlos:encode value="${interaction.significanceLabel}" context="html"/>
                &nbsp;&nbsp;&nbsp;EVIDENCE = <carlos:encode value="${interaction.evidenceLabel}" context="html"/><br/>
                <carlos:encode value="${interaction.comment}" context="html"/>
            </div>
        </c:forEach>
    </c:when>
    <c:when test="${page.unavailable}">
        <div>Drug to Drug Interaction Service not available</div>
    </c:when>
</c:choose>
