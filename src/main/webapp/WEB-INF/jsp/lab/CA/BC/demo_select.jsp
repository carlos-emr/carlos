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
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="demographic.search.msgSearchPatient"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/oscar.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/pathNetDemoSelect.js" defer="defer"/>
</head>
<body>
<form method="post" action="${ctx}/lab/CA/BC/ViewDemoSelect">
    <table class="DarkBG" style="width:100%;" role="presentation">
        <tr>
            <td style="height:40px; width:25px;"></td>
            <td class="align-left" style="width:90%; color:#4D4D4D;">
                <strong><span style="font-size:large;">CARLOS</span><span style="font-size:medium;"><fmt:message key="demographic.search.msgSearchPatient"/></span></strong>
            </td>
        </tr>
    </table>
    <table role="presentation">
        <tr>
            <td>
                <input type="hidden" name="pid" value="${carlos:forHtmlAttribute(page.pid)}"/>
                <label for="patientKeyword"><fmt:message key="demographic.search.msgSearchPatient"/></label>
                <input type="text" id="patientKeyword" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}"/>
                <fmt:message key="demographic.search.btnSearch" var="searchBtnLabel"/>
                <input type="submit" value="${carlos:forHtmlAttribute(searchBtnLabel)}"/>
            </td>
        </tr>
    </table>
    <table class="cell-spacing-2 cell-padding-2" style="width:100%; background-color:#ffffff;">
        <thead>
        <tr>
            <th scope="col" class="Text" style="width:10%;">
                <fmt:message key="demographic.demographicsearch2apptresults.demographicId" var="colDemoId"/>
                <input type="radio" name="column" value="DemographicNo" aria-label="${carlos:forHtmlAttribute(colDemoId)}"${page.column eq 'DemographicNo' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortDemographicNoUrl)}"><carlos:encode value="${colDemoId}"/></a>
            </th>
            <th scope="col" class="Text" style="width:20%;">
                <fmt:message key="demographic.search.formName" var="colLastName"/>
                <input type="radio" name="column" value="LastName" aria-label="${carlos:forHtmlAttribute(colLastName)}"${page.column eq 'LastName' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortLastNameUrl)}"><carlos:encode value="${colLastName}"/></a>
            </th>
            <th scope="col" class="Text" style="width:15%;">
                <fmt:message key="demographic.demographicsearch2apptresults.firstName" var="colFirstName"/>
                <input type="radio" name="column" value="FirstName" aria-label="${carlos:forHtmlAttribute(colFirstName)}"${page.column eq 'FirstName' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortFirstNameUrl)}"><carlos:encode value="${colFirstName}"/></a>
            </th>
            <th scope="col" class="Text align-center" style="width:10%;">
                <fmt:message key="demographic.demographicsearch2apptresults.optChart" var="colChart"/>
                <input type="radio" name="column" value="ChartNo" aria-label="${carlos:forHtmlAttribute(colChart)}"${page.column eq 'ChartNo' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortChartNoUrl)}"><carlos:encode value="${colChart}"/></a>
            </th>
            <th scope="col" class="Text align-center" style="width:2%;">
                <fmt:message key="demographic.demographicsearch2apptresults.sex" var="colSex"/>
                <input type="radio" name="column" value="Sex" aria-label="${carlos:forHtmlAttribute(colSex)}"${page.column eq 'Sex' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortSexUrl)}"><carlos:encode value="${colSex}"/></a>
            </th>
            <th scope="col" class="Text align-center" style="width:15%;">
                <fmt:message key="demographic.demographicsearch2apptresults.DOB" var="colDob"/>
                <input type="radio" name="column" value="YearOfBirth" aria-label="${carlos:forHtmlAttribute(colDob)}"${page.column eq 'YearOfBirth' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortYearOfBirthUrl)}"><carlos:encode value="${colDob}"/></a>
            </th>
            <th scope="col" class="Text align-center" style="width:2%;">
                <fmt:message key="demographic.demographicsearch2apptresults.rosterStatus" var="colStatus"/>
                <input type="radio" name="column" value="PatientStatus" aria-label="${carlos:forHtmlAttribute(colStatus)}"${page.column eq 'PatientStatus' ? ' checked' : ''}/>
                <a href="${carlos:forHtmlAttribute(page.sortPatientStatusUrl)}"><carlos:encode value="${colStatus}"/></a>
            </th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.rows}" var="row">
            <tr class="${row.odd ? 'LightBG' : 'WhiteBG'}">
                <td class="Text align-center">
                    <button type="button" class="link-button"
                            data-on-click="lab.pathNetDemoSelect.choose"
                            data-pid="${carlos:forHtmlAttribute(page.pid)}"
                            data-demographic-no="${carlos:forHtmlAttribute(row.demographicNo)}">
                        <carlos:encode value="${row.demographicNo}"/>
                    </button>
                </td>
                <td class="Text"><carlos:encode value="${row.lastName}"/></td>
                <td class="Text"><carlos:encode value="${row.firstName}"/></td>
                <td class="Text align-center"><carlos:encode value="${row.chartNo}"/></td>
                <td class="Text align-center"><carlos:encode value="${row.sex}"/></td>
                <td class="Text align-center no-wrap"><carlos:encode value="${row.birthDate}"/></td>
                <td class="Text align-center"><carlos:encode value="${row.patientStatus}"/></td>
            </tr>
        </c:forEach>
        <tr>
            <td colspan="3" class="SmallerText align-right" style="width:50%;">
                &nbsp;<c:if test="${not empty page.previousUrl}"><a href="${carlos:forHtmlAttribute(page.previousUrl)}">previous</a></c:if>
            </td>
            <td colspan="4" class="SmallerText align-left" style="width:50%;">
                | <c:if test="${not empty page.nextUrl}"><a href="${carlos:forHtmlAttribute(page.nextUrl)}">next</a></c:if>&nbsp;
            </td>
        </tr>
        </tbody>
    </table>
</form>
</body>
</html>
