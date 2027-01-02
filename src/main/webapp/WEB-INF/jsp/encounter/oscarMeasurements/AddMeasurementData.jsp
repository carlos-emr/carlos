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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    AddMeasurementData.jsp — flowsheet measurement entry (and single-reading edit/delete) form.
    Rendered by FlowsheetWindowController#newReading using CarlosAddMeasurementDataViewModel.
    @since 2027-01-02
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.Index.measurements"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:stylesheet href="/css/encounter/flowsheet/carlosAddMeasurementData.css"/>

    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <c:choose>
        <c:when test="${page.calendarLang eq 'calendar-es.js'}">
            <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
        </c:when>
        <c:when test="${page.calendarLang eq 'calendar-fr.js'}">
            <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
        </c:when>
        <c:when test="${page.calendarLang eq 'calendar-pl.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
        </c:when>
        <c:when test="${page.calendarLang eq 'calendar-pt.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
        </c:when>
        <c:otherwise>
            <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
        </c:otherwise>
    </c:choose>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/flowsheet/carlosAddMeasurementData.js" defer="defer"/>
</head>

<body class="BodyStyle" vlink="#0000FF"
      data-start="addMeasurement.init"
      data-settings="${carlos:forJsonAttribute(page.settings)}"
      data-info-icon="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/Information16x16.gif">

<table class="MainTable" id="scrollNumber1">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn" width="100">
            measurement
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><carlos:encode value="${page.patientNameAge}"/></td>
                    <td>&nbsp;</td>
                    <td style="text-align:right">
                        <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a>
                        | <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top">&nbsp;</td>
        <td valign="top" class="MainTableRightColumn">
            <c:if test="${not empty actionErrors}">
                <div class="action-errors">
                    <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
                </div>
            </c:if>

            <c:forEach items="${page.unavailable}" var="code">
                <p role="alert"><strong><carlos:encode value="${code}"/></strong>
                    <fmt:message key="encounter.healthtracker.entryUnavailable"/></p>
            </c:forEach>
            <c:if test="${not page.showForm and empty page.unavailable}">
                <p role="alert"><fmt:message key="encounter.healthtracker.entryUnavailable"/></p>
            </c:if>

            <c:if test="${page.showMasterDate}">
                <fieldset>
                    <legend><b>Master Date/Time</b></legend>
                    <div style="float:left;margin-left:30px;">
                        <label for="prevDate${carlos:forHtmlAttribute(page.masterDateIndex)}" class="fields">Obs Date/Time: </label>
                        <input type="text"
                               name="date-${carlos:forHtmlAttribute(page.masterDateIndex)}"
                               id="prevDate${carlos:forHtmlAttribute(page.masterDateIndex)}"
                               value="${carlos:forHtmlAttribute(page.masterDateValue)}"
                               size="17" data-on-change="addMeasurement.masterDateFill"/>
                        <c:if test="${not page.readOnly}">
                            <a id="date${carlos:forHtmlAttribute(page.masterDateIndex)}"><img
                                    title="Calendar"
                                    src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif"
                                    alt="Calendar" border="0"/></a>
                        </c:if>
                        <br/><font size="1">*Use this field to change the observation date/time for all items below.</font>
                    </div>
                </fieldset>
                <br/>
            </c:if>

            <c:if test="${page.showForm}">
                <c:choose>
                    <c:when test="${page.readOnly}">
                        <form action="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.saveAction)}"
                              id="measurementForm" method="post">
                    </c:when>
                    <c:otherwise>
                        <form action="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.saveAction)}"
                              id="measurementForm" method="post" data-on-submit="addMeasurement.submit">
                    </c:otherwise>
                </c:choose>
                    <c:if test="${not page.readOnly}">
                        <input type="hidden" name="carlosFormSubmission"
                               value="${carlos:forHtmlAttribute(page.formSubmissionToken)}"/>
                    </c:if>
                    <input type="hidden" name="numType" value="${carlos:forHtmlAttribute(page.numType)}"/>
                    <input type="hidden" name="groupName" value=""/>
                    <input type="hidden" name="css" value=""/>
                    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                    <input type="hidden" name="inputFrom" value="AddMeasurementData"/>
                    <input type="hidden" name="template" value="${carlos:forHtmlAttribute(page.templateName)}"/>

                    <c:if test="${page.readOnly}">
                        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(page.readingId)}"/>
                        <input type="hidden" name="deleteCheckbox" id="deleteCheck"
                               value="${carlos:forHtmlAttribute(page.readingId)}"/>
                        <c:if test="${not empty page.savedSummary}">
                            <fieldset>
                                <legend><carlos:encode value="${page.savedSummary.typeCode}"/></legend>
                                <carlos:encode value="${page.savedSummary.dateObserved}"/>
                                <strong><carlos:encode value="${page.savedSummary.dataField}"/></strong>
                                <carlos:encode value="${page.savedSummary.measuringInstruction}"/>
                                <p><carlos:encode value="${page.savedSummary.comments}"/></p>
                            </fieldset>
                        </c:if>
                    </c:if>

                    <c:forEach items="${page.rows}" var="row">
                        <input type="hidden" name="measurement" value="${carlos:forHtmlAttribute(row.measurementCode)}"/>
                        <input type="hidden" name="inputType-${carlos:forHtmlAttribute(row.rowIndex)}"
                               value="${carlos:forHtmlAttribute(row.inputType)}"/>
                        <input type="hidden" name="inputTypeDisplayName-${carlos:forHtmlAttribute(row.rowIndex)}"
                               value="${carlos:forHtmlAttribute(row.inputTypeDisplayName)}"/>
                        <input type="hidden" name="validation-${carlos:forHtmlAttribute(row.rowIndex)}"
                               value="${carlos:forHtmlAttribute(row.validationId)}"/>

                        <div class="prevention">
                            <fieldset>
                                <legend>Measurement : <carlos:encode value="${row.inputTypeDisplayName}"/></legend>
                                <div style="float:left;display:none;">
                                    <input type="radio" name="inputMInstrc-${carlos:forHtmlAttribute(row.rowIndex)}"
                                           value="${carlos:forHtmlAttribute(row.measuringInstruction)}" checked="checked"/>
                                </div>
                                <div style="float:left;margin-left:30px;">
                                    <label for="prevDate${carlos:forHtmlAttribute(row.rowIndex)}" class="fields">Obs Date/Time:</label>
                                    <input type="text"
                                           name="date-${carlos:forHtmlAttribute(row.rowIndex)}"
                                           id="prevDate${carlos:forHtmlAttribute(row.rowIndex)}"
                                           value="${carlos:forHtmlAttribute(row.dateValue)}" size="17"/>
                                    <c:if test="${not page.readOnly}">
                                        <a id="date${carlos:forHtmlAttribute(row.rowIndex)}"><img
                                                title="Calendar"
                                                src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif"
                                                alt="Calendar" border="0"/></a>
                                    </c:if>
                                    <br/>

                                    <label for="inputValue-${carlos:forHtmlAttribute(row.rowIndex)}" class="fields">
                                        <carlos:encode value="${row.valueName}"/>:
                                    </label>
                                    <c:choose>
                                        <c:when test="${row.dropdown}">
                                            <select id="inputValue-${carlos:forHtmlAttribute(row.rowIndex)}"
                                                    name="inputValue-${carlos:forHtmlAttribute(row.rowIndex)}">
                                                <option value=""></option>
                                                <c:forEach items="${row.options}" var="opt">
                                                    <option value="${carlos:forHtmlAttribute(opt.value)}"${opt.selected ? ' selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                                </c:forEach>
                                                <c:if test="${row.legacyValue}">
                                                    <%-- Legacy reading shown selected and disabled so it is neither hidden nor resubmitted. --%>
                                                    <option value="${carlos:forHtmlAttribute(row.textValue)}" selected="selected" disabled="disabled"><carlos:encode value="${row.textValue}"/></option>
                                                </c:if>
                                            </select>
                                            <c:if test="${row.legacyValue}">
                                                <span class="legacyValueNote" id="legacyValueNote-${carlos:forHtmlAttribute(row.rowIndex)}">Recorded under an earlier option list; shown for reference only and not saved again.</span>
                                            </c:if>
                                        </c:when>
                                        <c:otherwise>
                                            <input type="text"
                                                   id="inputValue-${carlos:forHtmlAttribute(row.rowIndex)}"
                                                   name="inputValue-${carlos:forHtmlAttribute(row.rowIndex)}"
                                                   size="5" value="${carlos:forHtmlAttribute(row.textValue)}"/><br/>
                                        </c:otherwise>
                                    </c:choose>
                                </div>
                                <br/>
                                <fieldset>
                                    <legend>Comments</legend>
                                    <textarea name="comments-${carlos:forHtmlAttribute(row.rowIndex)}"><carlos:encode value="${row.commentValue}"/></textarea>
                                </fieldset>
                            </fieldset>
                        </div>
                    </c:forEach>

                    <div id="errorDiv" style="display:none">
                        <ul id="errorList" style="color:red"></ul>
                    </div>
                    <br/>

                    <c:choose>
                        <c:when test="${page.readOnly}">
                            <input type="submit" name="delete" value="Delete" id="deleteButton"/>
                        </c:when>
                        <c:otherwise>
                            <input type="button" id="saveMeasurement" value="Save" data-on-click="addMeasurement.save"/>
                        </c:otherwise>
                    </c:choose>
                </form>
            </c:if>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
    </tr>
</table>
</body>
</html>
