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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarReport.CDMReport.btnContinue" var="continueLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="oscarReport.CDMReport.msgSelectCDMGroup"/></title>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/css/report/cdmReport.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/cdmReport.js" defer="defer"/>
    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <form action="${ctx}/oscarReport/oscarMeasurements/PatientsMetGuidelineCDMReport" method="post">
        <table class="MainTable" id="scrollNumber1" name="encounterTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="oscarReport.CDMReport.msgReport"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar">
                        <tr>
                            <td><fmt:message key="oscarReport.CDMReport.msgTitle"/></td>
                            <td><fmt:message key="oscarReport.CDMReport.msgSelectCDMGroup"/>
                                <select name="value(CDMgroup)">
                                    <c:forEach var="groupName" items="${CDMGroups}">
                                        <option value="${carlos:forHtmlAttribute(groupName)}">
                                                ${carlos:forHtml(groupName)}
                                        </option>
                                    </c:forEach>
                                </select></td>
                            <td class="cdm-text-right"><%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn"></td>
                <td class="MainTableRightColumn">
                    <table border="0" cellspacing="4" width="900">
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <td width="450" class="fieldBox"><fmt:message key="oscarReport.CDMReport.msgPercentageOfPatientWhoMetGuideline"/>
                                        </td>
                                        <td width="120" class="fieldBox"><input type="submit"
                                                                                value="${carlos:forHtmlAttribute(continueLabel)}"
                                                                                formaction="${ctx}/oscarReport/oscarMeasurements/PatientsMetGuidelineCDMReport"
                                                                                data-on-click="cdm.check-group"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="450" class="fieldBox"><fmt:message key="oscarReport.CDMReport.msgPercentageOfPatientInAbnormalRange"/>
                                        </td>
                                        <td width="120" class="fieldBox"><input type="submit"
                                                                                value="${carlos:forHtmlAttribute(continueLabel)}"
                                                                                formaction="${ctx}/oscarReport/oscarMeasurements/PatientsInAbnormalRangeCDMReport"
                                                                                data-on-click="cdm.check-group"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="450" class="fieldBox"><fmt:message key="oscarReport.CDMReport.msgFrequencyOfRelevantTestsBeingPerformed"/>
                                        </td>
                                        <td width="120" class="fieldBox"><input type="submit"
                                                                                value="${carlos:forHtmlAttribute(continueLabel)}"
                                                                                formaction="${ctx}/oscarReport/oscarMeasurements/FrequencyOfRelevantTestsCDMReport"
                                                                                data-on-click="cdm.check-group"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
                <td class="MainTableBottomRowRightColumn"></td>
            </tr>
        </table>
    </form>
    </body>
</html>
