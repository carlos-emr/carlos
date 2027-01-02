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
    Modifications by CARLOS Contributors, 2026.

--%>
<%--
    Purpose: Renders the patient chart's issue filter and diagnosis handoff.
    Features: Selects issue filters, shows resolved issues on request, and offers
    diagnosis actions using the owning case-management form.
    Parameters: check_issue contains selected code-type/code pairs. The controller
    of the chart supplies Issues, dxMap and resolvedIssuesHidden.
    @since 2026-10-24 (restored chart fragment)
--%>

<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/casemgmt/classicChart.js" defer="defer"/>

<c:if test="${page.canReadIssues()}">
<b>Issue Filter Create Report View:</b> <source:cdsSourceFields demographicNo="${page.demographicNo()}" category="ProblemList"/>

<table width="100%" border="0" cellpadding="0" cellspacing="1"
       bgcolor="#C0C0C0">
    <tr class="title">
        <th scope="col">Select</th>
        <th scope="col">Code</th>
        <th scope="col">Issue</th>
        <th scope="col">Location</th>
        <th scope="col">Acute</th>
        <th scope="col">Certain</th>
        <th scope="col">Major</th>
        <th scope="col">Resolved</th>
        <th scope="col">type</th>
        <th scope="col">Action</th>
    </tr>
    <c:forEach var="issue" items="${page.issues()}">
        <tr bgcolor="${issue.evenRow() ? '#EEEEFF' : 'white'}" align="center">
            <td>
                <input type="checkbox" name="check_issue"
                       aria-label="${carlos:forHtmlAttribute('Select issue '.concat(issue.code()).concat(': ').concat(issue.description()))}"
                       value="${carlos:forHtmlAttribute(issue.compositeId())}"
                       ${issue.checked() ? 'CHECKED' : ''}
                       data-on-change="casemgmt.chart.submitForm"/>
            </td>
            <td><carlos:encode value="${issue.code()}"/></td>
            <td bgcolor="${issue.allergyPriority() ? 'yellow' : ''}"><carlos:encode value="${issue.description()}"/></td>
            <td><carlos:encode value="${issue.location()}"/></td>
            <td><carlos:encode value="${issue.acute()}"/></td>
            <td><carlos:encode value="${issue.certain()}"/></td>
            <td><carlos:encode value="${issue.major()}"/></td>
            <td><carlos:encode value="${issue.resolved()}"/></td>
            <td><carlos:encode value="${issue.role()}"/></td>
            <td>
                <c:if test="${issue.majorIssue()}">
                    <c:choose>
                        <c:when test="${issue.inDxRegistry()}">Dx</c:when>
                        <c:otherwise>
                            <button type="button"
                                    style="border: 0; padding: 0; background: transparent; font: inherit; text-decoration: underline; cursor: pointer; color: blue"
                                    data-on-click="casemgmt.chart.addDx"
                                    data-action="${pageContext.request.contextPath}/CaseManagementViewAddToDiseaseRegistry"
                                    data-issue-code="${carlos:forHtmlAttribute(issue.code())}">+Dx</button>
                        </c:otherwise>
                    </c:choose>
                </c:if>
            </td>
        </tr>
    </c:forEach>
</table>
<c:if test="${page.resolvedIssuesHidden()}">
    <button type="button" style="border: 0; padding: 0; background: transparent; font: inherit; text-decoration: underline; cursor: pointer; color: blue"
            data-on-click="casemgmt.chart.toggleResolved" data-hide="false">show resolved issues</button>
</c:if>
<c:if test="${not page.resolvedIssuesHidden()}">
    <button type="button" style="border: 0; padding: 0; background: transparent; font: inherit; text-decoration: underline; cursor: pointer; color: blue"
            data-on-click="casemgmt.chart.toggleResolved" data-hide="true">hide resolved issues</button>
</c:if>
</c:if>
