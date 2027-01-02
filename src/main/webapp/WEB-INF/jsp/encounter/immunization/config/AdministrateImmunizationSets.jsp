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
    AdministrateImmunizationSets.jsp - Clinic Immunization Set Administration List

    Model: page (CarlosImmunizationSetListViewModel), assembled by
    ImmunizationSetViewModelAssembler via ImmunizationSetController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.immunization.config.administrativeImmunizationSets.btnAddNew" var="btnAddNewLabel"/>
<fmt:message key="encounter.immunization.config.administrativeImmunizationSets.btnSetlist" var="btnSetlistLabel"/>
<fmt:message key="encounter.immunization.config.administrativeImmunizationSets.btnDelList" var="btnDelListLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.config.administrativeImmunizationSets.title"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSet.js" defer="defer"/>
</head>
<body class="BodyStyle" data-start="encounter.immunization.set.focusWindow">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">
            <fmt:message key="encounter.immunization.config.administrativeImmunizationSets.msgImm"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td></td>
                    <td></td>
                    <td class="imm-align-right">
                        <a href="#" data-on-click="encounter.immunization.set.back"><fmt:message key="global.btnBack"/></a> |
                        <a href="#" data-on-click="encounter.immunization.set.close"><fmt:message key="global.btnClose"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn"></td>
        <td class="MainTableRightColumn">
            <form action="${carlos:forHtmlAttribute(page.changeAction())}" method="post">
                <table class="imm-half-width" border="0" cellspacing="1">
                    <tr>
                        <th>&nbsp;</th>
                        <th>
                            <c:if test="${page.deletedList()}"><span class="imm-deleted-marker">(Deleted)</span> </c:if>
                            <fmt:message key="encounter.immunization.config.administrativeImmunizationSets.msgImmName"/>
                        </th>
                        <th>
                            <fmt:message key="encounter.immunization.config.administrativeImmunizationSets.msgDateCreated"/>
                        </th>
                    </tr>
                    <c:forEach var="item" items="${page.sets()}" varStatus="line">
                        <tr class="${line.index % 2 == 0 ? 'imm-row-even' : 'imm-row-odd'}">
                            <td class="imm-col-checkbox">
                                <input type="checkbox" name="chkSetId" value="${carlos:forHtmlAttribute(item.id())}"/>
                            </td>
                            <td class="imm-col-name">
                                <a href="${carlos:forHtmlAttribute(item.displayUrl())}"
                                   data-on-click="open-window"
                                   data-window="immSet"
                                   data-window-size="1024x768">${carlos:forHtmlContent(item.name())}</a>
                            </td>
                            <td class="imm-align-center">${carlos:forHtmlContent(item.formattedCreateDate())}</td>
                        </tr>
                    </c:forEach>
                </table>
                <br/>
                <table class="imm-half-width" border="0" cellspacing="1">
                    <tr>
                        <td>
                            <button type="submit">
                                <c:choose>
                                    <c:when test="${page.deletedList()}"><fmt:message key="encounter.immunization.config.administrativeImmunizationSets.btnRestore"/></c:when>
                                    <c:otherwise><fmt:message key="encounter.immunization.config.administrativeImmunizationSets.btnDelete"/></c:otherwise>
                                </c:choose>
                            </button>
                        </td>
                        <td class="imm-align-right">
                            <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnAddNewLabel)}"
                                   data-on-click="encounter.immunization.set.navigate"
                                   data-target-url="${carlos:forHtmlAttribute(page.addNewUrl())}"/>
                            <c:choose>
                                <c:when test="${page.deletedList()}">
                                    <input type="button" name="action" value="${carlos:forHtmlAttribute(btnSetlistLabel)}"
                                           data-on-click="encounter.immunization.set.navigate"
                                           data-target-url="${carlos:forHtmlAttribute(page.toggleListUrl())}"/>
                                </c:when>
                                <c:otherwise>
                                    <input type="button" name="action" value="${carlos:forHtmlAttribute(btnDelListLabel)}"
                                           data-on-click="encounter.immunization.set.navigate"
                                           data-target-url="${carlos:forHtmlAttribute(page.toggleListUrl())}"/>
                                </c:otherwise>
                            </c:choose>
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
