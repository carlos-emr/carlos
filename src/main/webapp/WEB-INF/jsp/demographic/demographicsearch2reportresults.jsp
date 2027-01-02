<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnBack" var="backLabel"/>

<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographicsearch2apptresults.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/demographic/demographicsearch2reportresults.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicsearch2reportresults.js" defer="defer"/>
</head>
<body class="report-picker-body">
<div data-start="demographic.report-picker"
     data-original-page="${carlos:forHtmlAttribute(picker.originalPage)}"
     data-caisi="${picker.caisi ? 'true' : 'false'}"
     data-form-name="${carlos:forHtmlAttribute(picker.formName)}"
     data-element-name="${carlos:forHtmlAttribute(picker.elementName)}"
     data-element-id="${carlos:forHtmlAttribute(picker.elementId)}">

    <table role="presentation" class="report-picker-header-table">
        <tr class="subject">
            <td class="heading-cell"><fmt:message key="demographic.demographicsearch2apptresults.patientsRecord"/></td>
        </tr>
    </table>
    <div class="report-picker-divider"></div>

    <div class="report-picker-keywords">
        <fmt:message key="demographic.demographicsearch2apptresults.msgKeywords"/> <carlos:encode value="${picker.keyword}"/>
    </div>

    <div class="report-picker-center">
        <form method="post" name="addform" action="${pageContext.request.contextPath}/appointment/addappointment">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="demographic_no" value=""/>
            <input type="hidden" name="chart_no" value=""/>
            <input type="hidden" name="demographicNoParam" value=""/>
            <input type="hidden" name="firstNameParam" value=""/>
            <input type="hidden" name="lastNameParam" value=""/>

            <c:forEach items="${picker.addFormHiddenFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>

            <table class="report-picker-table">
                <thead>
                <tr class="title">
                    <th scope="col" class="report-picker-col-id"><fmt:message key="demographic.demographicsearch2apptresults.demographicId"/></th>
                    <th scope="col" class="report-picker-col-last"><fmt:message key="demographic.demographicsearch2apptresults.lastName"/></th>
                    <th scope="col" class="report-picker-col-first"><fmt:message key="demographic.demographicsearch2apptresults.firstName"/></th>
                    <th scope="col" class="report-picker-col-age"><fmt:message key="demographic.demographicsearch2apptresults.age"/></th>
                    <th scope="col" class="report-picker-col-roster"><fmt:message key="demographic.demographicsearch2apptresults.rosterStatus"/></th>
                    <th scope="col" class="report-picker-col-sex"><fmt:message key="demographic.demographicsearch2apptresults.sex"/></th>
                    <th scope="col" class="report-picker-col-dob"><fmt:message key="demographic.demographicsearch2apptresults.DOB"/></th>
                    <th scope="col" class="report-picker-col-doctor"><fmt:message key="demographic.demographicsearch2apptresults.doctor"/></th>
                </tr>
                </thead>
                <tbody>
                <c:if test="${picker.hasNoResults}">
                    <tr>
                        <td colspan="8"><fmt:message key="demographic.search.noResultsWereFound"/></td>
                    </tr>
                </c:if>
                <c:forEach items="${picker.rows}" var="row">
                    <tr class="${row.alternateRow ? 'report-picker-row-alt' : 'report-picker-row'}"
                        data-on-click="report-picker.select-row"
                        data-demographic-no="${carlos:forHtmlAttribute(row.demographicNo)}"
                        data-last-name="${carlos:forHtmlAttribute(row.encodedLastName)}"
                        data-first-name="${carlos:forHtmlAttribute(row.encodedFirstName)}"
                        data-chart-no="${carlos:forHtmlAttribute(row.encodedChartNo)}">
                        <td>
                            <input type="button" class="mbttn" name="pick_demographic"
                                   value="${carlos:forHtmlAttribute(row.demographicNo)}"
                                   data-on-click="report-picker.select-button"/>
                        </td>
                        <td><carlos:encode value="${row.displayLastName}"/></td>
                        <td><carlos:encode value="${row.displayFirstName}"/></td>
                        <td><carlos:encode value="${row.age}"/></td>
                        <td><carlos:encode value="${row.rosterStatus}"/></td>
                        <td><carlos:encode value="${row.sex}"/></td>
                        <td><carlos:encode value="${row.dob}"/></td>
                        <td><carlos:encode value="${row.doctor}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </form>

        <c:if test="${picker.showCreateNew}">
            <fmt:message key="demographic.search.noResultsWereFound"/>
            <form method="post" action="${pageContext.request.contextPath}/demographic/ViewDemographicAddARecordHtm">
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <c:forEach items="${picker.createNewFields}" var="field">
                    <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
                </c:forEach>
                <button type="submit" class="btn btn-link p-0"><fmt:message key="demographic.search.btnCreateNew"/></button>
            </form>
        </c:if>

        <form method="post" name="nextform" action="${pageContext.request.contextPath}/demographic/ViewDemographicSearch2ReportResults">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="limit2" value="${carlos:forHtmlAttribute(picker.limit)}"/>
            <c:if test="${picker.hasPrevPage}">
                <button type="submit" class="btn btn-secondary" id="prevPageButton" name="limit1" value="${carlos:forHtmlAttribute(picker.prevOffset)}"><fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage"/></button>
            </c:if>
            <c:if test="${picker.hasNextPage}">
                <button type="submit" class="btn btn-secondary" id="nextPageButton" name="limit1" value="${carlos:forHtmlAttribute(picker.nextOffset)}"><fmt:message key="demographic.demographicsearch2apptresults.btnNextPage"/></button>
            </c:if>
            <c:forEach items="${picker.nextHiddenFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>
        </form>
    </div>

    <button type="button" class="plain-button" data-on-click="report-picker.back">
        <img src="${pageContext.request.contextPath}/images/leftarrow.gif" alt="" class="report-picker-back-icon"/>
        <carlos:encode value="${backLabel}"/>
    </button>
</div>
</body>
</html>
