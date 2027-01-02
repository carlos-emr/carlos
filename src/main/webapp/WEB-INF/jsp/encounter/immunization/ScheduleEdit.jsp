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
    ScheduleEdit.jsp - Record Immunization Dose Popup

    Model: page (CarlosImmunizationScheduleEditViewModel), assembled by
    ImmunizationScheduleViewModelAssembler via ImmunizationWindowController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title>Record Immunization</title>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSchedule.js" defer="defer"/>
</head>
<body class="BodyStyle">
<div data-start="encounter.immunization.edit"
     data-node="${carlos:forHtmlAttribute(page.node())}"
     data-default-provider="${carlos:forHtmlAttribute(page.loggedInProviderNo())}">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn">record immunization</td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBarShort">
                <tr>
                    <td class="Header imm-header-cell">
                        <c:if test="${page.hasHeaderPatient()}">${carlos:forHtmlContent(page.patientLastName())}, ${carlos:forHtmlContent(page.patientFirstName())} ${carlos:forHtmlContent(page.patientSex())} ${carlos:forHtmlContent(page.patientAge())}</c:if>
                    </td>
                    <td></td>
                    <td class="imm-text-right-nowrap"> |</td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn"></td>
        <td class="MainTableRightColumn">
            <form name="scheduleEditForm">
                <table>
                    <tr>
                        <td class="imm-set-title-bold">&nbsp;${carlos:forHtmlContent(page.immName())}</td>
                    </tr>
                    <tr>
                        <td class="imm-set-title-bold">
                            <input type="radio" name="chkStatus" value="0" checked="checked"
                                   data-on-click="encounter.immunization.changeStatus" data-status="0"/>
                            <span class="imm-status-label"
                                  data-on-click="encounter.immunization.selectStatus" data-status="0">Not Given</span>
                        </td>
                    </tr>
                    <tr>
                        <td class="imm-set-title-bold">
                            <input type="radio" name="chkStatus" value="1"
                                   data-on-click="encounter.immunization.changeStatus" data-status="1"/>
                            <span class="imm-status-label"
                                  data-on-click="encounter.immunization.selectStatus" data-status="1">Immunization Given</span>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table class="imm-edit-subtable">
                                <tr>
                                    <td class="imm-align-right" width="120px">Given Date:</td>
                                    <td>
                                        <input type="hidden" id="givenDate"/>
                                        <input type="text" id="givenYear" class="imm-edit-date-input" maxlength="4"/>
                                        <b>-</b>
                                        <select id="givenMonth">
                                            <option value="1">January</option>
                                            <option value="2">February</option>
                                            <option value="3">March</option>
                                            <option value="4">April</option>
                                            <option value="5">May</option>
                                            <option value="6">June</option>
                                            <option value="7">July</option>
                                            <option value="8">August</option>
                                            <option value="9">September</option>
                                            <option value="10">October</option>
                                            <option value="11">November</option>
                                            <option value="12">December</option>
                                        </select>
                                        <b>-</b>
                                        <input type="text" id="givenDay" class="imm-edit-date-input" maxlength="2"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td class="imm-align-right">Lot Number:</td>
                                    <td><input type="text" id="lot"/></td>
                                </tr>
                                <tr>
                                    <td class="imm-align-right">Provider:</td>
                                    <td>
                                        <select id="provider">
                                            <c:forEach var="prov" items="${page.providers()}">
                                                <option value="${carlos:forHtmlAttribute(prov.value())}">${carlos:forHtmlContent(prov.label())}</option>
                                            </c:forEach>
                                        </select>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td class="imm-set-title-bold">
                            <input type="radio" name="chkStatus" value="2"
                                   data-on-click="encounter.immunization.changeStatus" data-status="2"/>
                            <span class="imm-status-label"
                                  data-on-click="encounter.immunization.selectStatus" data-status="2">Refused</span>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table class="imm-edit-subtable">
                                <tr>
                                    <td class="imm-align-right" width="120px">Refused Date:</td>
                                    <td>
                                        <input type="hidden" id="refusedDate"/>
                                        <input type="text" id="refusedYear" class="imm-edit-date-input" maxlength="4"/>
                                        <b>-</b>
                                        <select id="refusedMonth">
                                            <option value="1">January</option>
                                            <option value="2">February</option>
                                            <option value="3">March</option>
                                            <option value="4">April</option>
                                            <option value="5">May</option>
                                            <option value="6">June</option>
                                            <option value="7">July</option>
                                            <option value="8">August</option>
                                            <option value="9">September</option>
                                            <option value="10">October</option>
                                            <option value="11">November</option>
                                            <option value="12">December</option>
                                        </select>
                                        <b>-</b>
                                        <input type="text" id="refusedDay" class="imm-edit-date-input" maxlength="2"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <br/>
                            <div class="imm-set-title-bold">Comments</div>
                            <textarea id="comments" class="imm-edit-comments"></textarea>
                        </td>
                    </tr>
                    <tr>
                        <td class="imm-align-right">
                            <br/>
                            <input type="button" class="imm-edit-btn-wide"
                                   data-on-click="encounter.immunization.saveEdit" value="Save and Close"/>
                            <input type="button" class="imm-edit-btn-wide"
                                   data-on-click="close-window" value="Cancel"/>
                        </td>
                    </tr>
                </table>
            </form>
        </td>
    </tr>
</table>
</div>
</body>
</html>
