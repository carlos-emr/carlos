<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Schedule.jsp - Patient Immunization Schedule

    Model: page (CarlosImmunizationScheduleViewModel), assembled by
    ImmunizationScheduleViewModelAssembler via ImmunizationScheduleController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="global.btnSave" var="btnSaveLabel"/>
<fmt:message key="encounter.immunization.Schedule.btnConf" var="btnConfLabel"/>
<fmt:message key="global.btnClose" var="btnCloseLabel"/>
<fmt:message key="encounter.immunization.Schedule.msgRecordImm" var="recordImmTitle"/>
<fmt:message key="encounter.immunization.Schedule.msgRefused" var="refusedLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.Schedule.title"/></title>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSchedule.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div data-start="encounter.immunization.schedule"
     data-edit-base-url="${carlos:forHtmlAttribute(page.editBaseUrl())}"
     data-demo-no="${carlos:forHtmlAttribute(page.demoNo())}"
     data-record-imm-title="${carlos:forHtmlAttribute(recordImmTitle)}"
     data-refused-label="${carlos:forHtmlAttribute(refusedLabel)}">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">
            <fmt:message key="encounter.immunization.Schedule.msgImm"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td class="Header imm-header-cell">
                        ${carlos:forHtmlContent(page.patientLastName())}, ${carlos:forHtmlContent(page.patientFirstName())} ${carlos:forHtmlContent(page.patientSex())} ${carlos:forHtmlContent(page.patientAge())}
                    </td>
                    <td></td>
                    <td class="imm-text-right-nowrap">
                        <a href="#" data-on-click="encounter.immunization.close"><fmt:message key="global.btnClose"/></a> |
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr class="imm-vertical-top">
        <td class="MainTableLeftColumn"></td>
        <td class="MainTableRightColumn">
            <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/saveSchedule" method="post">
                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demoNo())}"/>
                <table name="encounterTableRightCol" class="imm-full-width">
                    <tr>
                        <td>
                            <table border="0">
                                <tr>
                                    <td>
                                        <input type="button" value="${carlos:forHtmlAttribute(btnSaveLabel)}"
                                               data-on-click="encounter.immunization.save" class="imm-action-btn"/>
                                    </td>
                                    <td class="imm-align-right">
                                        <input type="button" value="${carlos:forHtmlAttribute(btnConfLabel)}"
                                               data-on-click="encounter.immunization.navigate"
                                               data-target-url="${carlos:forHtmlAttribute(page.configUrl())}"
                                               class="imm-action-btn"/>
                                    </td>
                                    <td>
                                        <input type="button" value="Show All"
                                               data-on-click="encounter.immunization.navigate"
                                               data-target-url="${carlos:forHtmlAttribute(page.showAllUrl())}"
                                               class="imm-action-btn"/>
                                    </td>
                                    <td>
                                        <input type="button" value="${carlos:forHtmlAttribute(btnCloseLabel)}"
                                               data-on-click="close-window" class="imm-action-btn"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <input type="hidden" name="scheduleVersion" value="${carlos:forHtmlAttribute(page.scheduleVersion())}"/>
                            <c:forEach var="set" items="${page.sets()}">
                                <c:if test="${set.visible()}">
                                    <div class="imm-set-title-bold">
                                        <input type="checkbox" id="chkSet${carlos:forHtmlAttribute(set.index())}"
                                               data-on-click="encounter.immunization.toggleSet"
                                               data-target-id="tblSet${carlos:forHtmlAttribute(set.index())}"/>
                                        <a href="#" class="${set.deleted() ? 'imm-deleted-set' : ''}"
                                           data-on-click="encounter.immunization.toggleSetName"
                                           data-target-id="tblSet${carlos:forHtmlAttribute(set.index())}"
                                           data-checkbox-id="chkSet${carlos:forHtmlAttribute(set.index())}">${carlos:forHtmlContent(set.name())}</a>
                                        &nbsp;&nbsp;
                                        <c:choose>
                                            <c:when test="${not set.deleted()}">
                                                <a href="#"
                                                   data-on-click="encounter.immunization.mutateSet"
                                                   data-mutation-kind="delete"
                                                   data-set-index="${carlos:forHtmlAttribute(set.index())}"
                                                   data-confirm-message="Are you sure you want to delete this record ?">del</a>
                                            </c:when>
                                            <c:otherwise>
                                                <a href="#"
                                                   data-on-click="encounter.immunization.mutateSet"
                                                   data-mutation-kind="restore"
                                                   data-set-index="${carlos:forHtmlAttribute(set.index())}"
                                                   data-confirm-message="Are you sure you want to restore this record ?">restore</a>
                                            </c:otherwise>
                                        </c:choose>
                                    </div>
                                </c:if>
                                <table cellpadding="2" cellspacing="0" border="2px" rules="all"
                                       id="tblSet${carlos:forHtmlAttribute(set.index())}" class="imm-hidden">
                                    <c:if test="${set.showHeaders()}">
                                        <tr>
                                            <td class="head">&nbsp;</td>
                                            <c:forEach var="colName" items="${set.columns()}">
                                                <td class="head">${carlos:forHtmlContentWithBreakMarkers(colName)}&nbsp;</td>
                                            </c:forEach>
                                            <td class="head"><fmt:message key="encounter.immunization.Schedule.msgComments"/></td>
                                        </tr>
                                    </c:if>
                                    <c:forEach var="row" items="${set.rows()}">
                                        <tr>
                                            <c:choose>
                                                <c:when test="${row.editableName()}">
                                                    <td class="head" id="${carlos:forHtmlAttribute(row.nameFieldId())}">
                                                        <span class="imm-full-width">
                                                            <input type="text" class="imm-full-width"
                                                                   name="${carlos:forHtmlAttribute(row.nameFieldId())}_text" value=""/>
                                                        </span>
                                                    </td>
                                                </c:when>
                                                <c:otherwise>
                                                    <td class="head">${carlos:forHtmlContent(row.name())}</td>
                                                </c:otherwise>
                                            </c:choose>
                                            <c:forEach var="cell" items="${row.cells()}">
                                                <c:choose>
                                                    <c:when test="${cell.present()}">
                                                        <td class="${carlos:forHtmlAttribute(cell.cellClass())}"
                                                            id="${carlos:forHtmlAttribute(cell.fieldId())}">
                                                            <span class="imm-full-width">
                                                                <input type="hidden" name="${carlos:forHtmlAttribute(cell.fieldId())}_givenDate"
                                                                       value="${carlos:forHtmlAttribute(cell.givenDate())}"/>
                                                                <input type="hidden" name="${carlos:forHtmlAttribute(cell.fieldId())}_refusedDate"
                                                                       value="${carlos:forHtmlAttribute(cell.refusedDate())}"/>
                                                                <input type="hidden" name="${carlos:forHtmlAttribute(cell.fieldId())}_lot"
                                                                       value="${carlos:forHtmlAttribute(cell.lot())}"/>
                                                                <input type="hidden" name="${carlos:forHtmlAttribute(cell.fieldId())}_provider"
                                                                       value="${carlos:forHtmlAttribute(cell.provider())}"/>
                                                                <input type="hidden" name="${carlos:forHtmlAttribute(cell.fieldId())}_comments"
                                                                       value="${carlos:forHtmlAttribute(cell.comments())}"/>
                                                                <span id="${carlos:forHtmlAttribute(cell.fieldId())}_label" class="imm-dose-label">
                                                                    <c:choose>
                                                                        <c:when test="${not empty cell.givenDate()}">${carlos:forHtmlContent(cell.givenDate())}</c:when>
                                                                        <c:when test="${not empty cell.refusedDate()}"><fmt:message key="encounter.immunization.Schedule.msgRefused"/> ${carlos:forHtmlContent(cell.refusedDate())}</c:when>
                                                                        <c:otherwise>&nbsp;</c:otherwise>
                                                                    </c:choose>
                                                                </span>
                                                                <span class="imm-dose-edit-wrap">
                                                                    <button type="button" class="imm-edit-trigger"
                                                                            data-on-click="encounter.immunization.editDose"
                                                                            data-node-name="${carlos:forHtmlAttribute(cell.fieldId())}"
                                                                            data-col-name="${carlos:forHtmlAttribute(cell.colName())}">
                                                                        <img class="imm-edit-icon"
                                                                             src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/img/edit.gif"
                                                                             alt="Edit"/>
                                                                    </button>
                                                                </span>
                                                            </span>
                                                        </td>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <td class="grey">&nbsp;</td>
                                                    </c:otherwise>
                                                </c:choose>
                                            </c:forEach>
                                            <td id="${carlos:forHtmlAttribute(row.commentsFieldId())}">
                                                <c:choose>
                                                    <c:when test="${row.editableComments()}">
                                                        <span class="imm-full-width">
                                                            <input type="text" class="imm-full-width"
                                                                   name="${carlos:forHtmlAttribute(row.commentsFieldId())}_text"
                                                                   value="${carlos:forHtmlAttribute(row.commentsText())}"/>
                                                        </span>
                                                    </c:when>
                                                    <c:otherwise>${carlos:forHtmlContent(row.commentsText())}</c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </c:forEach>
                            <table>
                                <tr>
                                    <td>
                                        <input type="button" value="${carlos:forHtmlAttribute(btnSaveLabel)}"
                                               data-on-click="encounter.immunization.save" class="imm-action-btn"/>
                                    </td>
                                    <td>
                                        <input type="button" value="${carlos:forHtmlAttribute(btnConfLabel)}"
                                               data-on-click="encounter.immunization.navigate"
                                               data-target-url="${carlos:forHtmlAttribute(page.configUrl())}"
                                               class="imm-action-btn"/>
                                    </td>
                                    <td>
                                        <input type="button" value="Show All"
                                               data-on-click="encounter.immunization.navigate"
                                               data-target-url="${carlos:forHtmlAttribute(page.showAllUrl())}"
                                               class="imm-action-btn"/>
                                    </td>
                                    <td>
                                        <input type="button" value="${carlos:forHtmlAttribute(btnCloseLabel)}"
                                               data-on-click="close-window" class="imm-action-btn"/>
                                    </td>
                                </tr>
                            </table>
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

<%-- Keep this separate from the save form: HTML does not permit nested forms. --%>
<form id="scheduleMutationForm" method="post"
      action="${carlos:forHtmlAttribute(page.deleteAction())}"
      data-delete-action="${carlos:forHtmlAttribute(page.deleteAction())}"
      data-restore-action="${carlos:forHtmlAttribute(page.restoreAction())}"
      class="imm-hidden">
    <input type="hidden" name="scheduleVersion" value="${carlos:forHtmlAttribute(page.scheduleVersion())}"/>
    <input type="hidden" name="tblSet"/>
    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demoNo())}"/>
</form>
</div>
</body>
</html>
