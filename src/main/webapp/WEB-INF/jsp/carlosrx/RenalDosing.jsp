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
    Displays renal dosing information for atcCode and demographicNo. divId identifies the
    requesting medication card so each lookup updates the correct panel.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:stylesheet href="/css/rx/renalDosing.css"/>
<carlos:script src="/js/rx/renalDosing.js" defer="defer"/>
<div data-renal-dosing-panel class="rx-renal-panel">
    <h3>Dosing Information <small><button type="button" class="btn btn-link"
        data-on-click="rx.refreshRenalDosing"
        data-div-id="${carlos:forHtmlAttribute(page.divId)}"
        data-atc-code="${carlos:forHtmlAttribute(page.atcCode)}">Refresh</button></small></h3>
    <c:if test="${not page.equated}">
        <p><output><fmt:message key="oscarRx.renal.unusableObservations"/> <fmt:message key="oscarRx.renal.highlightRange"/></output></p>
    </c:if>
    <details open><summary><fmt:message key="oscarRx.renal.details"/></summary>
    <c:if test="${page.undatedCreatinine}">
        <p><output><fmt:message key="oscarRx.renal.undated"/></output></p>
    </c:if>
    <table class="sofT">
        <tr class="heading">
            <th>Clcr</th>
            <th>Recommendation</th>
        </tr>
        <c:forEach items="${page.doses}" var="dose">
            <tr class="${dose.selected ? 'selected' : ''}">
                <td><carlos:encode value="${dose.clcrRange}" context="html"/></td>
                <td><carlos:encode value="${dose.recommendation}" context="html"/></td>
            </tr>
        </c:forEach>
    </table>

    <div class="rx-renal-equation-wrap">
        <table class="equation">
            <tr>
                <th rowspan="2" class="rx-renal-eq-middle">Clcr
                    <c:choose>
                        <c:when test="${page.clcrMissing}"><span class="rx-renal-na">N/A</span></c:when>
                        <c:otherwise><carlos:encode value="${page.clcrDisplay}" context="html"/></c:otherwise>
                    </c:choose> =</th>
                <td class="rx-renal-eq-center">
                    (140 -
                    <c:choose>
                        <c:when test="${page.ageMissing}"><span class="rx-renal-na">N/A</span></c:when>
                        <c:otherwise><carlos:encode value="${page.ageDisplay}" context="html"/></c:otherwise>
                    </c:choose>[age] ) X
                    <c:choose>
                        <c:when test="${page.weightMissing}"><span class="rx-renal-na">N/A</span></c:when>
                        <c:otherwise><carlos:encode value="${page.weightDisplay}" context="html"/></c:otherwise>
                    </c:choose>
                    <button type="button" class="rx-link"
                            data-on-click="rx.openRenalMeasurements"
                            data-url="${pageContext.request.contextPath}/encounter/oscarMeasurements/SetupMeasurements?groupName=Renal%20Dosing&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}">
                        [kg <carlos:encode value="${page.weightDateText}" context="html"/>]
                    </button> X 1.25
                </td>
                <c:if test="${page.female}">
                    <td rowspan="2" class="rx-renal-female-factor"> X 0.85</td>
                </c:if>
            </tr>
            <tr>
                <td class="rx-renal-eq-denom">
                    <c:choose>
                        <c:when test="${page.creatinineMissing}"><span class="rx-renal-na">N/A</span></c:when>
                        <c:otherwise><carlos:encode value="${page.creatinineDisplay}" context="html"/></c:otherwise>
                    </c:choose> sCr
                    <button type="button" class="rx-link"
                            data-on-click="rx.openRenalMeasurements"
                            data-url="${pageContext.request.contextPath}/encounter/oscarMeasurements/SetupMeasurements?groupName=Renal%20Dosing&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}">
                        [umol/L <carlos:encode value="${page.creatinineDateText}" context="html"/>]
                    </button>
                </td>
            </tr>
        </table>
    </div>

    <div class="rx-renal-moreinfo"><carlos:encode value="${page.moreInfo}" context="html"/></div>
    </details>
</div>
