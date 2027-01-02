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
    ScheduleConfig.jsp - Configure Immunization Schedule Templates

    Model: page (CarlosImmunizationScheduleConfigViewModel), assembled by
    ImmunizationScheduleViewModelAssembler via ImmunizationScheduleController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.immunization.ScheduleConfig.addTemplate" var="addTemplateLabel"/>
<fmt:message key="global.btnCancel" var="btnCancelLabel"/>
<fmt:message key="encounter.immunization.ScheduleConfig.createTemplate" var="createTemplateLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.ScheduleConfig.title"/></title>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSchedule.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">
            <fmt:message key="encounter.immunization.ScheduleConfig.msgImm"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td class="Header imm-header-cell">
                        ${carlos:forHtmlContent(page.patientLastName())}, ${carlos:forHtmlContent(page.patientFirstName())} ${carlos:forHtmlContent(page.patientSex())} ${carlos:forHtmlContent(page.patientAge())}
                    </td>
                    <td></td>
                    <td class="imm-text-right-nowrap">
                        <a href="#" data-on-click="encounter.immunization.back"><fmt:message key="global.btnBack"/></a> |
                        <a href="#" data-on-click="encounter.immunization.close"><fmt:message key="global.btnClose"/></a> |
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn"></td>
        <td class="MainTableRightColumn">
            <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/saveConfig" method="post">
                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demoNo())}"/>
                <c:forEach var="opt" items="${page.options()}">
                    <div class="imm-set-title-bold">
                        <input type="checkbox" name="chkSet" value="${carlos:forHtmlAttribute(opt.id())}"/>
                        ${carlos:forHtmlContent(opt.name())}
                    </div>
                </c:forEach>
                <br/>
                <table class="imm-config-table-width">
                    <tr>
                        <td>
                            <input type="submit" name="submit" value="${carlos:forHtmlAttribute(addTemplateLabel)}"/>
                            <input type="button" value="${carlos:forHtmlAttribute(btnCancelLabel)}"
                                   data-on-click="encounter.immunization.navigate"
                                   data-target-url="${carlos:forHtmlAttribute(page.cancelUrl())}"/>
                        </td>
                        <td class="imm-align-right">
                            <input type="button" value="${carlos:forHtmlAttribute(createTemplateLabel)}"
                                   data-on-click="encounter.immunization.navigate"
                                   data-target-url="${carlos:forHtmlAttribute(page.createTemplateUrl())}"/>
                        </td>
                    </tr>
                </table>
            </form>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>
</body>
</html>
