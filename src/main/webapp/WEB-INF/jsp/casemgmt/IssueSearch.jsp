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



<%-- Updated by Eugene Petruhin on 08 jan 2009 while fixing #2482832 & #2494061 --%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Issue Search</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/casemgmt.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/issueSearch.js" defer="defer"/>
</head>

<body>
<form action="${pageContext.request.contextPath}/CaseManagementEntryIssueSearch" method="post">
    <c:if test="${not empty page.chartContext}">
        <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext)}"/>
    </c:if>
    <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
    <input type="hidden" name="providerNo" id="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
    <input type="hidden" name="lastPage" value="true"/>
    <input type="hidden" name="change_diagnosis" value="${carlos:forHtmlAttribute(page.changeDiagnosis)}"/>
    <input type="hidden" name="changeDiagnosisIssueId" value="${carlos:forHtmlAttribute(page.changeDiagnosisIssueId)}"/>

    <c:if test="${page.fromCasemgmt}">
        <input type="hidden" name="from" value="casemgmt"/>
    </c:if>

    <b>Client name: <i><carlos:encode value="${page.demoName}"/></i></b>
    <br><br>

    <carlos:messages value="${actionErrors}" cssClass="errorMessage error"/>

    <p><b><label for="issue-search">Search the Issue </label></b></p>
    <input type="text" id="issue-search" name="searString"/>
    <input type="submit" value="search" formaction="${pageContext.request.contextPath}/CaseManagementEntryIssueSearch"/>

    <c:if test="${page.showList}">
        <p><b>Issue List</b></p>
        <table class="cell-spacing-1 cell-padding-0" style="width: 100%; border: 0; background-color: #C0C0C0;">
            <tr class="title">
                <th scope="col"></th>
                <th scope="col">Issue Location</th>
                <th scope="col">Issue Code</th>
                <th scope="col">Issue Description</th>
                <th scope="col">Issue Role</th>
            </tr>

            <c:forEach var="row" items="${page.rows}" varStatus="status">
                <tr class="align-center" style="background-color: ${status.index % 2 == 0 ? '#EEEEFF' : 'white'};">
                    <td>
                        <%-- Which issue, not which row: a search in another tab replaces the results in the session.
                             Only one issue can take the place of a diagnosis. --%>
                        <input type="${page.changeDiagnosis == 'true' ? 'radio' : 'checkbox'}" id="issue-result-${carlos:forHtmlAttribute(status.index)}" name="issueId" value="${carlos:forHtmlAttribute(row.issueId)}"/>
                    </td>
                    <td>${row.community ? 'Community' : 'Local'}</td>
                    <td><carlos:encode value="${row.code}"/></td>
                    <td style="${row.allergy ? 'background-color: yellow;' : ''}">
                        <label for="issue-result-${carlos:forHtmlAttribute(status.index)}"><carlos:encode value="${row.description}"/></label>
                    </td>
                    <td><carlos:encode value="${row.role}"/></td>
                </tr>
            </c:forEach>
        </table>
        <br>
        <input type="button" value="add checked issue" name="submit_add_issue"
               data-address="${carlos:forHtmlAttribute(page.addActionPath)}"
               data-on-click="casemgmt.issueSearch.addIssue"/>
    </c:if>

    <input type="submit" value="back to notes"
           data-back-url="${carlos:forHtmlAttribute(page.backUrl)}"
           data-on-click="casemgmt.issueSearch.back"/>
</form>
</body>
</html>
