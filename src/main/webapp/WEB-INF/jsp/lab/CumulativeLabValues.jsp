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
<%--
  Purpose: Display cumulative laboratory values for the selected patient.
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
    <title><fmt:message key="lab.cumulativeLab.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/lab/cumulativeLabValues.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-tooltip.js" defer="defer"/>
    <carlos:script src="/js/lab/cumulativeLabValues.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div data-start="lab.cumulativeLabValues" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="lab.cumulativeLab.title"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" role="presentation">
                    <tr>
                        <td><carlos:encode value="${page.patientNameAge}"/></td>
                        <td>&nbsp;</td>
                        <td class="align-right">
                            <a href="${ctx}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                            <a href="${ctx}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn valign-top">
                <div class="leftBox">
                    <h3>&nbsp;<fmt:message key="lab.cumulativeLab.labs"/></h3>
                    <div class="lab-sidebar-list">
                        <ul class="list-group">
                            <c:forEach items="${page.tests}" var="test">
                                <li class="list-group-item py-1 px-2">
                                    <button type="button"
                                            class="btn btn-link p-0 text-start focus-ring"
                                            aria-label="${carlos:forHtmlAttribute(test.testName)}"
                                            data-on-click="lab.addCumulativeRow"
                                            data-lab-type="${carlos:forHtmlAttribute(test.labType)}"
                                            data-test-name="${carlos:forHtmlAttribute(test.testName)}"
                                            data-ident-code="${carlos:forHtmlAttribute(test.identCodeEscaped)}">
                                        <carlos:encode value="${test.displayName}"/>
                                    </button>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </div>
            </td>
            <td class="MainTableRightColumn valign-top">
                <p><output id="cumulativeLabStatus" role="status"></output></p>
                <div id="cumulativeLab"></div>
                <div class="lab-hidden-target">
                    <div id="dd"></div>
                </div>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
        </tr>
    </table>
</div>
</body>
</html>
