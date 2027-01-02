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
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title>CARLOS PathNET - Patient Linking</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/oscar.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/pathNetIndex.js" defer="defer"/>
</head>
<body>
<form id="patientLinkForm" action="${ctx}/lab/CA/BC/LinkPathnetPatients" method="post"
      data-start="lab.pathNetIndex"
      data-demo-select-url="${carlos:forHtmlAttribute(page.demoSelectBaseUrl)}"
      data-report-url="${carlos:forHtmlAttribute(page.reportBaseUrl)}">
    <input type="hidden" name="pid" value=""/>
    <input type="hidden" name="demo_id" value=""/>
    <table class="cell-spacing-0 cell-padding-0" style="width:100%; background-color:#D3D3D3;" role="presentation">
        <tr>
            <td style="height:40px; width:25px;"></td>
            <td class="align-left" style="width:50%; color:#4D4D4D;">
                <strong><span style="font-size:large;">CARLOS</span><span style="font-size:medium;">PathNET - Patient Linking</span></strong>
            </td>
            <td class="Text align-right">
                <a href="${ctx}/lab/CA/BC/ViewSearchReports">Search Lab Reports</a>&nbsp;
            </td>
        </tr>
    </table>
    <table class="cell-spacing-2 cell-padding-2" style="width:100%;">
        <thead>
        <tr style="background-color:#E6E6E6;">
            <th scope="colgroup" class="Text align-center" colspan="6" style="border-right:#464646 1px solid;">Lab Information</th>
            <th scope="colgroup" class="Text align-center" colspan="3" style="border-left:#464646 1px solid;">Demographic Information</th>
        </tr>
        <tr>
            <th scope="col" class="Header">Valid</th>
            <th scope="col" class="Header">Patient</th>
            <th scope="col" class="Header">BirthDate</th>
            <th scope="col" class="Header">Gender</th>
            <th scope="col" class="Header">Ordered By</th>
            <th scope="col" class="Header" style="border-right:#464646 1px solid;">Copies To</th>
            <th scope="col" class="Header" style="border-left:#464646 1px solid;">Demo. No.</th>
            <th scope="col" class="Header">Name</th>
            <th scope="col" class="Header">BirthDate</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.rows}" var="row">
            <tr class="${row.odd ? 'WhiteBG' : 'LightBG'}">
                <td class="Text">
                    <input type="hidden" name="revision_${carlos:forHtmlAttribute(row.pid)}"
                           value="${carlos:forHtmlAttribute(row.revision)}"/>
                    <input type="checkbox" name="chk" value="${carlos:forHtmlAttribute(row.pid)}"
                           aria-label="Confirm patient link for report ${carlos:forHtmlAttribute(row.pid)}. ${carlos:forHtmlAttribute(row.patientName)}"${row.hasDemographic ? '' : ' disabled'}/>
                </td>
                <td class="Text">
                    <a href="${ctx}/lab/CA/BC/ViewReport?pid=${carlos:forUriComponent(row.pid)}"
                       data-on-click="lab.pathNetIndex.openReport"
                       data-pid="${carlos:forHtmlAttribute(row.pid)}"><carlos:encode value="${row.patientName}"/></a>
                </td>
                <td class="Text"><carlos:encode value="${row.dateOfBirth}"/></td>
                <td class="Text align-center"><carlos:encode value="${row.sex}"/></td>
                <td class="Text"><carlos:encode value="${row.orderingProvider}"/></td>
                <td class="Text" style="border-right:#464646 1px solid;"><carlos:encode value="${row.resultCopiesTo}"/></td>
                <td class="Text" style="border-left:#464646 1px solid;">
                    <button type="button" data-on-click="lab.pathNetIndex.openDemo"
                            data-pid="${carlos:forHtmlAttribute(row.pid)}">
                        <c:choose>
                            <c:when test="${row.hasDemographic}"><carlos:encode value="${row.demographicNo}"/></c:when>
                            <c:otherwise>Select patient</c:otherwise>
                        </c:choose>
                    </button>
                </td>
                <td class="Text"><carlos:encode value="${row.demographicName}"/></td>
                <td class="Text"><carlos:encode value="${row.demographicDob}"/></td>
            </tr>
        </c:forEach>
        <tr>
            <td colspan="9" class="align-left"><input type="submit" value="Link"/></td>
        </tr>
        </tbody>
    </table>
</form>
</body>
</html>
