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
<fmt:message key="oscarReport.CDMReport.msgStartDate" var="startDateLabel"/>
<fmt:message key="oscarReport.CDMReport.msgEndDate" var="endDateLabel"/>
<fmt:message key="oscarReport.CDMReport.msgTest" var="testLabel"/>
<fmt:message key="oscarReport.CDMReport.msgExactly" var="exactlyLabel"/>
<fmt:message key="oscarReport.CDMReport.msgMoreThan" var="moreThanLabel"/>
<fmt:message key="oscarReport.CDMReport.msgLessThan" var="lessThanLabel"/>
<fmt:message key="oscarReport.CDMReport.btnGenerateReport" var="generateLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<c:set var="calYear" value="${carlos:forUriComponent(calendarYear)}"/>
<c:set var="calMonth" value="${carlos:forUriComponent(calendarMonth)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="oscarReport.CDMReport.msgFrequencyOfRelevantTestsBeingPerformed"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/css/report/cdmReport.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/cdmReport.js" defer="defer"/>
    </head>
    <body topmargin="0" leftmargin="0" vlink="#0000FF" data-start="cdm.focus-window">
    <%@ include file="cdmValidationErrors.jspf" %>
    <form name="RptInitializeFrequencyOfRelevantTestsCDMReportForm"
          action="${ctx}/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport" method="post">
        <input type="hidden" name="cdmFormContext" value="${carlos:forHtmlAttribute(cdmFormContext)}" />
        <table class="MainTable" id="scrollNumber1" name="encounterTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="oscarReport.CDMReport.msgReport"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar">
                        <tr>
                            <td><fmt:message key="oscarReport.CDMReport.msgTitle"/>: ${carlos:forHtml(CDMGroup)}</td>
                            <td></td>
                            <td class="cdm-text-right"><%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn">&nbsp;</td>
                <td class="MainTableRightColumn">
                    <table border="0" cellspacing="4" width="900">
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <td class="nameBox" colspan="4"><fmt:message key="oscarReport.CDMReport.msgNumberOfPatientsSeen"/></td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="subTitles" width="2"></th>
                                        <th align="left" class="subTitles" width="120"><fmt:message key="oscarReport.CDMReport.msgStartDate"/></th>
                                        <th align="left" class="subTitles" width="120"><fmt:message key="oscarReport.CDMReport.msgEndDate"/></th>
                                        <th align="left" class="subTitles" width="650"></th>
                                    </tr>
                                    <tr>
                                        <td width="2" class="fieldBox" bgcolor="#ddddff"><input
                                                type="checkbox" name="patientSeenCheckbox" value="ctr"
                                                <c:if test="${cdmForm.selected('patientSeenCheckbox', 'ctr', true)}">checked="checked"</c:if>/></td>
                                        <td width="120" class="fieldBox" bgcolor="#ddddff"><input
                                                type="text" name="startDateA" aria-label="${carlos:forHtmlAttribute(startDateLabel)}"
                                                value="${carlos:forHtmlAttribute(cdmForm.value('startDateA', 0, lastYear))}" size="10"> <button type="button" aria-label="${carlos:forHtmlAttribute(startDateLabel)}"
                                                data-on-click="cdm.open-calendar"
                                                data-calendar-url="${ctx}/oscarReport/ViewOscarReportCalendarPopup?type=startDateA&amp;year=${calYear}&amp;month=${calMonth}&amp;form=RptInitializeFrequencyOfRelevantTestsCDMReportForm"><img src="${ctx}/images/calendar.gif" alt="" /></button>
                                        </td>
                                        <td width="120" class="fieldBox" bgcolor="#ddddff"><input
                                                type="text" name="endDateA" aria-label="${carlos:forHtmlAttribute(endDateLabel)}"
                                                value="${carlos:forHtmlAttribute(cdmForm.value('endDateA', 0, today))}" size="10"> <button type="button" aria-label="${carlos:forHtmlAttribute(endDateLabel)}"
                                                data-on-click="cdm.open-calendar"
                                                data-calendar-url="${ctx}/oscarReport/ViewOscarReportCalendarPopup?type=endDateA&amp;year=${calYear}&amp;month=${calMonth}&amp;form=RptInitializeFrequencyOfRelevantTestsCDMReportForm"><img src="${ctx}/images/calendar.gif" alt="" /></button>
                                        </td>
                                        <td width="450" class="fieldBox" bgcolor="#ddddff"></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <c:if test="${not empty messages}">
                                            <c:forEach var="msg" items="${messages}">
                                                ${carlos:forHtml(msg)}
                                                <br>
                                            </c:forEach>
                                        </c:if>
                                    </tr>
                                    <tr>
                                        <td class="nameBox" colspan="9"><fmt:message key="oscarReport.CDMReport.msgFrequencyOfRelevantTestsBeingPerformed"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="subTitles" width="2"></th>
                                        <th align="left" class="subTitles" width="4"><fmt:message key="oscarReport.CDMReport.msgTest"/></th>
                                        <th align="left" class="subTitles" width="200"><fmt:message key="oscarReport.CDMReport.msgTestDescription"/></th>
                                        <th align="left" class="subTitles" width="200"><fmt:message key="oscarReport.CDMReport.msgMeasuringInstruction"/></th>
                                        <th align="left" class="subTitles" width="80"><fmt:message key="oscarReport.CDMReport.msgExactly"/></th>
                                        <th align="left" class="subTitles" width="80"><fmt:message key="oscarReport.CDMReport.msgMoreThan"/></th>
                                        <th align="left" class="subTitles" width="80"><fmt:message key="oscarReport.CDMReport.msgLessThan"/></th>
                                        <th align="left" class="subTitles" width="120"><fmt:message key="oscarReport.CDMReport.msgStartDate"/></th>
                                        <th align="left" class="subTitles" width="120"><fmt:message key="oscarReport.CDMReport.msgEndDate"/></th>
                                    </tr>
                                    <c:forEach var="measurementType" items="${measurementTypes.measurementTypeVector}" varStatus="ctr">
                                        <c:set var="displayNameAttr" value="${carlos:forHtmlAttribute(measurementType.typeDisplayName)}"/>
                                        <c:set var="mInstrcList" value="${measurementTypes.measuringInstrcBeanVector[ctr.index].measuringInstrcVector}"/>
                                        <tr>
                                            <td width="2" class="fieldBox" bgcolor="#ddddff"><input
                                                    type="checkbox" name="frequencyCheckbox" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(testLabel)}" value="${ctr.index}" <c:if test="${cdmForm.selected('frequencyCheckbox', ctr.index, false)}">checked="checked"</c:if>/></td>
                                            <td width="4" class="fieldBox" bgcolor="#ddddff">${carlos:forHtml(measurementType.typeDisplayName)}</td>
                                            <td width="200" class="fieldBox" bgcolor="#ddddff">${carlos:forHtml(measurementType.typeDesc)}</td>
                                            <td width="200" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"><input type="text" name="exactly" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(exactlyLabel)}" value="${carlos:forHtmlAttribute(cdmForm.value('exactly', ctr.index, ''))}" size="6"/></td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"><input type="text" name="moreThan" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(moreThanLabel)}" value="${carlos:forHtmlAttribute(cdmForm.value('moreThan', ctr.index, ''))}" size="6"/></td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"><input type="text" name="lessThan" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(lessThanLabel)}" value="${carlos:forHtmlAttribute(cdmForm.value('lessThan', ctr.index, ''))}" size="6"/></td>
                                            <td width="120" class="fieldBox" bgcolor="#ddddff"><input type="text" name="startDateD" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(startDateLabel)}" value="${carlos:forHtmlAttribute(cdmForm.value('startDateD', ctr.index, lastYear))}" size="10">
                                                <button type="button" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(startDateLabel)}"
                                                        data-on-click="cdm.open-calendar"
                                                        data-calendar-url="${ctx}/oscarReport/ViewOscarReportCalendarPopup?type=startDateD%5B${ctr.index}%5D&amp;year=${calYear}&amp;month=${calMonth}&amp;form=RptInitializeFrequencyOfRelevantTestsCDMReportForm"><img src="${ctx}/images/calendar.gif" alt="" /></button>
                                            </td>
                                            <td width="120" class="fieldBox" bgcolor="#ddddff"><input type="text" name="endDateD" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(endDateLabel)}" value="${carlos:forHtmlAttribute(cdmForm.value('endDateD', ctr.index, today))}" size="10">
                                                <button type="button" aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(endDateLabel)}"
                                                        data-on-click="cdm.open-calendar"
                                                        data-calendar-url="${ctx}/oscarReport/ViewOscarReportCalendarPopup?type=endDateD%5B${ctr.index}%5D&amp;year=${calYear}&amp;month=${calMonth}&amp;form=RptInitializeFrequencyOfRelevantTestsCDMReportForm"><img src="${ctx}/images/calendar.gif" alt="" /></button>
                                                <input type="hidden" name="value(measurementTypeD${ctr.index})" value="${carlos:forHtmlAttribute(measurementType.type)}"/>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td width="2" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="4" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="200" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="200" class="fieldBox" bgcolor="#ddddff">
                                                <table>
                                                    <%-- See InitializePatientsMetGuidelineCDMReport.jsp: row N's instructions are
                                                         the Nth handler of measurementTypes, including legacy stored ones. --%>
                                                    <c:forEach var="mInstrc" items="${mInstrcList}" varStatus="index">
                                                        <tr>
                                                            <td><c:set var="cdmInstructionName" value="value(mInstrcsCheckboxD${ctr.index}${index.index})"/><input type="checkbox"
                                                                       name="value(mInstrcsCheckboxD${ctr.index}${index.index})"
                                                                       aria-label="${displayNameAttr} - ${carlos:forHtmlAttribute(mInstrc.measuringInstrc)}"
                                                                       <c:if test="${cdmForm.selected(cdmInstructionName, mInstrc.measuringInstrc, true)}">checked="checked"</c:if>
                                                                       value="${carlos:forHtmlAttribute(mInstrc.measuringInstrc)}"/>
                                                                ${carlos:forHtml(mInstrc.measuringInstrc)}
                                                            </td>
                                                        </tr>
                                                    </c:forEach>
                                                </table>
                                                <input type="hidden" name="value(mNbInstrcsD${ctr.index})" value="${carlos:forHtmlAttribute(empty mInstrcList ? 0 : mInstrcList.size())}"/>
                                            </td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="80" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="120" class="fieldBox" bgcolor="#ddddff"></td>
                                            <td width="120" class="fieldBox" bgcolor="#ddddff"></td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
                <td class="MainTableBottomRowRightColumn">
                    <table>
                        <tr>
                            <td align="left"><input type="submit" name="submitBtn"
                                                    value="${carlos:forHtmlAttribute(generateLabel)}"/>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>

    </body>
</html>
