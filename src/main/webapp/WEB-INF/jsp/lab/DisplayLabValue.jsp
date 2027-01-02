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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="lab.cumulativeLab3.unknownFlag" var="unknownFlag"/>
<div class="preventionSection" id="preventionSection${carlos:forHtmlAttribute(page.suffix)}">
    <div class="headPrevention" id="headPrevention${carlos:forHtmlAttribute(page.suffix)}">
        <p>
            <span id="ahead${carlos:forHtmlAttribute(page.suffix)}"
                  data-carlos-tooltip-header="${carlos:forHtmlAttribute(page.testName)}"
                  style="font-weight:bold;">
                <carlos:encode value="${page.displayName}"/>
            </span>
        </p>
    </div>
    <c:if test="${page.hasUnmatchedResults}">
        <p class="alert alert-warning" role="alert">
            <fmt:message key="lab.measurementHistory.unmatched"/>
        </p>
    </c:if>
    <c:if test="${page.noResults}">
        <p class="alert alert-info" data-carlos-lab-history-unavailable="true">
            <fmt:message key="lab.measurementHistory.unavailable"/>
        </p>
    </c:if>
    <c:forEach items="${page.rows}" var="row">
        <div class="preventionProcedure"
             id="preventionProcedure${carlos:forHtmlAttribute(row.idSuffix)}"
             data-carlos-tooltip-header="${carlos:forHtmlAttribute(row.tooltipHeader)}"
             data-carlos-tooltip-body="${carlos:forHtmlAttribute(row.tooltipBody)}">
            <c:choose>
                <c:when test="${not empty row.reportUrl}">
                    <a href="${carlos:forHtmlAttribute(row.reportUrl)}"
                       class="lab-value-link ${carlos:forHtmlAttribute(row.rowHighlightClass)}"
                       data-on-click="open-window"
                       data-window="labReport"
                       data-window-size="960x660">
                        <carlos:encode value="${row.result}" context="htmlWithBreakMarkers"/><c:if test="${row.unknownFlag}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if>
                        &nbsp;&nbsp;&nbsp; <carlos:encode value="${row.collectionDate}"/>
                    </a>
                </c:when>
                <c:otherwise>
                    <p class="${carlos:forHtmlAttribute(row.rowHighlightClass)}">
                        <carlos:encode value="${row.result}" context="htmlWithBreakMarkers"/><c:if test="${row.unknownFlag}"> <abbr title="${carlos:forHtmlAttribute(unknownFlag)}">?</abbr></c:if>
                        &nbsp;&nbsp;&nbsp; <carlos:encode value="${row.collectionDate}"/>
                    </p>
                </c:otherwise>
            </c:choose>
        </div>
    </c:forEach>
</div>
